package com.zerosum.account.domain;

public enum AccountType {
  SAVINGS,
  CURRENT,
  PREMIUM,
  /** Bank-owned accounts (CASH-0000, FEES-0000). Never opened by customers; may go negative. */
  SYSTEM
}
