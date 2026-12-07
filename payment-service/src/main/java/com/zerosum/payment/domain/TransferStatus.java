package com.zerosum.payment.domain;

import java.util.EnumSet;
import java.util.Set;

/**
 * The transfer state machine:
 *
 * <pre>
 *   PENDING ──debit ok──▶ DEBITED ──credit ok──▶ CREDITED ──▶ COMPLETED
 *      │                     │
 *      │ debit rejected      │ credit rejected / debit outcome unknown
 *      ▼                     ▼
 *    FAILED ◀──reversed── COMPENSATING
 * </pre>
 *
 * COMPLETED and FAILED are final. Every move is checked here, so a bug can't, say, complete a
 * transfer that was never debited.
 */
public enum TransferStatus {
  PENDING,
  DEBITED,
  CREDITED,
  COMPLETED,
  COMPENSATING,
  FAILED;

  public boolean canMoveTo(TransferStatus next) {
    return allowedNext().contains(next);
  }

  public boolean isFinal() {
    return this == COMPLETED || this == FAILED;
  }

  private Set<TransferStatus> allowedNext() {
    return switch (this) {
      case PENDING -> EnumSet.of(DEBITED, COMPENSATING, FAILED);
      case DEBITED -> EnumSet.of(CREDITED, COMPENSATING);
      case CREDITED -> EnumSet.of(COMPLETED);
      case COMPENSATING -> EnumSet.of(FAILED);
      case COMPLETED, FAILED -> EnumSet.noneOf(TransferStatus.class);
    };
  }
}
