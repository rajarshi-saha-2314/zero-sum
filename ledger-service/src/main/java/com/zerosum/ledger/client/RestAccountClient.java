package com.zerosum.ledger.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zerosum.web.client.RemoteCalls;
import com.zerosum.web.client.ServiceCallInterceptor;
import com.zerosum.web.client.ServiceClients;
import java.util.List;
import java.util.UUID;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class RestAccountClient implements AccountClient {

  private static final ParameterizedTypeReference<List<AccountBalance>> BALANCES =
      new ParameterizedTypeReference<>() {};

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
  public List<AccountBalance> allBalances() {
    return RemoteCalls.call(
        () -> http.get().uri("/internal/v1/accounts/balances").retrieve().body(BALANCES));
  }

  @Override
  public void requireOwnAccount(UUID accountId, String userToken) {
    RemoteCalls.call(
        () ->
            http.get()
                .uri("/api/v1/accounts/{id}", accountId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                .retrieve()
                .toBodilessEntity());
  }
}
