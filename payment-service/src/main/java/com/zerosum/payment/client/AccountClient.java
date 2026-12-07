package com.zerosum.payment.client;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * What payment-service needs from account-service. Every method throws {@code RemoteCallException}:
 * {@code isRejected()} means "definitely not applied", otherwise the outcome is unknown and the
 * (idempotent) call may be retried.
 *
 * <p>In Phase 4 the three money-moving calls become Kafka commands; the interface keeps the
 * transfer logic independent of the transport.
 */
public interface AccountClient {

  /** Reads an account as the user (their own JWT), so account-service enforces ownership. */
  SourceAccount getOwnAccount(UUID accountId, String userToken);

  DestinationAccount findByNumber(String accountNumber);

  OperationResult debit(UUID accountId, OperationRequest request);

  OperationResult credit(UUID accountId, OperationRequest request);

  OperationResult reverseDebit(UUID accountId, OperationRequest request);

  record SourceAccount(
      UUID id, String accountNumber, String type, String status, String currency) {}

  record DestinationAccount(
      UUID id, String accountNumber, UUID customerId, String type, String status, String currency) {

    public boolean isSystem() {
      return "SYSTEM".equals(type);
    }
  }

  record OperationRequest(
      UUID operationId, UUID transferId, BigDecimal amount, BigDecimal fee, UUID requestedBy) {}

  record OperationResult(
      UUID operationId,
      UUID transferId,
      UUID accountId,
      String type,
      BigDecimal amount,
      boolean replayed) {}
}
