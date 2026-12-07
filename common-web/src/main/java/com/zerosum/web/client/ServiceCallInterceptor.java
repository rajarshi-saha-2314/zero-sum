package com.zerosum.web.client;

import com.zerosum.web.CorrelationIdFilter;
import com.zerosum.web.security.ServiceTokenProvider;
import java.io.IOException;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

/**
 * For outgoing calls to other ZeroSum services: passes the correlation id along, and authenticates
 * as this service unless the caller already set an Authorization header (e.g. a forwarded user
 * token).
 */
public class ServiceCallInterceptor implements ClientHttpRequestInterceptor {

  private final ServiceTokenProvider tokens;

  public ServiceCallInterceptor(ServiceTokenProvider tokens) {
    this.tokens = tokens;
  }

  @Override
  public ClientHttpResponse intercept(
      HttpRequest request, byte[] body, ClientHttpRequestExecution execution) throws IOException {
    HttpHeaders headers = request.getHeaders();
    if (!headers.containsKey(HttpHeaders.AUTHORIZATION)) {
      headers.setBearerAuth(tokens.token());
    }
    String correlationId = MDC.get(CorrelationIdFilter.MDC_KEY);
    if (correlationId != null) {
      headers.set(CorrelationIdFilter.HEADER, correlationId);
    }
    return execution.execute(request, body);
  }
}
