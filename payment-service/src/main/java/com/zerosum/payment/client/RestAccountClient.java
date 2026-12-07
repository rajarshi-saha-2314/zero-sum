package com.zerosum.payment.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zerosum.web.client.RemoteCalls;
import com.zerosum.web.client.ServiceCallInterceptor;
import java.net.http.HttpClient;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Synchronous REST implementation (Phase 2). Internal calls authenticate with this service's own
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
    HttpClient httpClient =
        HttpClient.newBuilder().connectTimeout(properties.connectTimeout()).build();
    JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
    requestFactory.setReadTimeout(properties.readTimeout());
    this.http =
        builder
            .baseUrl(properties.baseUrl())
            .requestFactory(requestFactory)
            .requestInterceptor(serviceCalls)
            .defaultStatusHandler(
                HttpStatusCode::isError, RemoteCalls.apiErrorHandler(objectMapper))
            .build();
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

  @Override
  public OperationResult debit(UUID accountId, OperationRequest request) {
    return post("/internal/v1/accounts/{id}/debit", accountId, request);
  }

  @Override
  public OperationResult credit(UUID accountId, OperationRequest request) {
    return post("/internal/v1/accounts/{id}/credit", accountId, request);
  }

  @Override
  public OperationResult reverseDebit(UUID accountId, OperationRequest request) {
    return post("/internal/v1/accounts/{id}/reverse-debit", accountId, request);
  }

  private OperationResult post(String path, UUID accountId, OperationRequest request) {
    return RemoteCalls.call(
        () ->
            http.post().uri(path, accountId).body(request).retrieve().body(OperationResult.class));
  }
}
