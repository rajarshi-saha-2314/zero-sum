package com.zerosum.common.events;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Saga command from payment-service to account-service (topic {@code zerosum.account.commands}).
 * {@code operationId} is deterministic per transfer step, so the step applies at most once even if
 * the command is delivered many times.
 */
public record AccountCommand(
    UUID messageId,
    Type type,
    UUID transferId,
    UUID accountId,
    UUID operationId,
    BigDecimal amount,
    BigDecimal fee,
    UUID requestedBy) {

  public enum Type {
    DEBIT,
    CREDIT,
    REVERSE_DEBIT
  }
}
