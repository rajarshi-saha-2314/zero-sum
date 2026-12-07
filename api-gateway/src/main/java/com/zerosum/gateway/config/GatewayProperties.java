package com.zerosum.gateway.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "zerosum.gateway")
public record GatewayProperties(
    Routes routes, RateLimit rateLimit, long maxRequestBytes, List<String> corsAllowedOrigins) {

  public record Routes(
      String accountUri, String paymentUri, String ledgerUri, String notificationUri) {}

  public record RateLimit(int requestsPerMinute) {}
}
