package com.zerosum.payment.client;

import java.util.UUID;

/**
 * The account reads payment-service needs while validating a transfer (REST). The money moves
 * themselves are Kafka commands (see TransferSagaOrchestrator). Throws {@code RemoteCallException}.
 */
public interface AccountClient {

  /** Reads an account as the user (their own JWT), so account-service enforces ownership. */
  SourceAccount getOwnAccount(UUID accountId, String userToken);

  DestinationAccount findByNumber(String accountNumber);

  record SourceAccount(
      UUID id, String accountNumber, String type, String status, String currency) {}

  record DestinationAccount(
      UUID id, String accountNumber, UUID customerId, String type, String status, String currency) {

    public boolean isSystem() {
      return "SYSTEM".equals(type);
    }
  }
}
