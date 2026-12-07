package com.zerosum.account.domain;

/** A transfer step applied to an account on behalf of payment-service. */
public enum OperationType {
  /** Take amount + fee from the source; the fee goes to FEES-0000. */
  DEBIT,
  /** Pay the amount into the destination. */
  CREDIT,
  /** Compensation: give the debit (amount + fee) back to the source. */
  REVERSE_DEBIT
}
