package com.zerosum.gateway.filter;

import com.zerosum.gateway.config.GatewayProperties;
import com.zerosum.gateway.config.SecurityConfig;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * Per-IP limit (fixed one-minute window, in memory) and a maximum request body size, applied before
 * authentication so floods are cheap to reject. In-memory is enough for one gateway instance;
 * several instances would share counters in Redis instead.
 */
@Component
@Order(-200)
public class RateLimitFilter implements WebFilter {

  private record Window(long minute, AtomicInteger count) {}

  private final Map<String, Window> windows = new ConcurrentHashMap<>();
  private final int perMinute;
  private final long maxBytes;

  public RateLimitFilter(GatewayProperties properties) {
    this.perMinute = properties.rateLimit().requestsPerMinute();
    this.maxBytes = properties.maxRequestBytes();
  }

  @Override
  public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
    if (exchange.getRequest().getHeaders().getContentLength() > maxBytes) {
      return SecurityConfig.error(
          exchange, HttpStatus.PAYLOAD_TOO_LARGE, "VALIDATION_FAILED", "Request body too large");
    }
    String path = exchange.getRequest().getURI().getPath();
    if (path.startsWith("/actuator/") || path.equals("/livez") || path.equals("/readyz")) {
      return chain.filter(exchange);
    }
    long minute = System.currentTimeMillis() / 60_000;
    Window window =
        windows.compute(
            ClientIp.of(exchange),
            (ip, current) ->
                current == null || current.minute() != minute
                    ? new Window(minute, new AtomicInteger())
                    : current);
    if (window.count().incrementAndGet() > perMinute) {
      exchange.getResponse().getHeaders().set("Retry-After", "60");
      return SecurityConfig.error(
          exchange, HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "Too many requests, slow down");
    }
    return chain.filter(exchange);
  }
}
