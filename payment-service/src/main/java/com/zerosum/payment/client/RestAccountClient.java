package com.zerosum.payment.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zerosum.web.client.RemoteCalls;
import com.zerosum.web.client.ServiceCallInterceptor;
import com.zerosum.web.client.ServiceClients;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * REST implementation of the account reads. Internal calls authenticate with this service's own
 * SERVICE token (added by {@link ServiceCallInterceptor}); the source-account read forwards the
 * user's token instead.
 */
@Component
public class RestAccountClient implements AccountClient {

  private final RestClient http;

  public RestAccountClient(
      RestClient.Builder builder,
      AccountClientProperties properties,
      ServiceCallInterceptor serviceCalls,
      ObjectMapper objectMapper) {
    this.http =
        ServiceClients.create(
            builder,
            properties.baseUrl(),
            properties.connectTimeout(),
            properties.readTimeout(),
            serviceCalls,
            objectMapper);
  }

  @Override
  public SourceAccount getOwnAccount(UUID accountId, String userToken) {
    return RemoteCalls.call(
        () ->
            http.get()
                .uri("/api/v1/accounts/{id}", accountId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                .retrieve()
                .body(SourceAccount.class));
  }

  @Override
  public DestinationAccount findByNumber(String accountNumber) {
    return RemoteCalls.call(
        () ->
            http.get()
                .uri("/internal/v1/accounts/by-number/{number}", accountNumber)
                .retrieve()
                .body(DestinationAccount.class));
  }
}
