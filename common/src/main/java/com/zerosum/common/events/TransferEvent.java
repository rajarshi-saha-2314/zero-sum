package com.zerosum.common.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** A transfer reached a final state (topic {@code zerosum.transfer.events}). */
public record TransferEvent(
    UUID messageId,
    Type type,
    UUID transferId,
    UUID initiatedBy,
    UUID sourceAccountId,
    UUID destinationAccountId,
    UUID destinationCustomerId,
    BigDecimal amount,
    BigDecimal fee,
    String currency,
    String failureCode,
    Instant occurredAt) {

  public enum Type {
    TRANSFER_COMPLETED,
    TRANSFER_FAILED
  }
}
