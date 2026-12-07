package com.zerosum.web.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zerosum.common.ledger.JournalEntryRequest;
import org.springframework.web.client.RestClient;

/** Synchronous REST implementation (Phase 3); Phase 4 sends a Kafka command instead. */
public class RestLedgerClient implements LedgerClient {

  private final RestClient http;

  public RestLedgerClient(
      RestClient.Builder builder,
      LedgerClientProperties properties,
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
  public RecordedEntry record(JournalEntryRequest entry) {
    return RemoteCalls.call(
        () ->
            http.post()
                .uri("/internal/v1/journal-entries")
                .body(entry)
                .retrieve()
                .body(RecordedEntry.class));
  }
}
