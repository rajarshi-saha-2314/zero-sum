package com.zerosum.web.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Builds RestClients for calls to other ZeroSum services, all configured the same way. */
public final class ServiceClients {

  private ServiceClients() {}

  /**
   * Bounded timeouts (a hung service must not hold our threads forever), this service's token and
   * correlation id on every call, and 4xx/5xx mapped to {@link RemoteCallException}.
   */
  public static RestClient create(
      RestClient.Builder builder,
      String baseUrl,
      Duration connectTimeout,
      Duration readTimeout,
      ServiceCallInterceptor serviceCalls,
      ObjectMapper objectMapper) {
    HttpClient httpClient = HttpClient.newBuilder().connectTimeout(connectTimeout).build();
    JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
    requestFactory.setReadTimeout(readTimeout);
    return builder
        .baseUrl(baseUrl)
        .requestFactory(requestFactory)
        .requestInterceptor(serviceCalls)
        .defaultStatusHandler(HttpStatusCode::isError, RemoteCalls.apiErrorHandler(objectMapper))
        .build();
  }
}
