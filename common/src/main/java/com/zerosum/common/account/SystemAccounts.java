package com.zerosum.common.account;

import java.util.UUID;

/**
 * Well-known ids of the bank-owned accounts, seeded by account-service
 * (V3__seed_system_accounts.sql) and referenced by the ledger postings of every service.
 */
public final class SystemAccounts {

  /** Money entering or leaving the bank (deposits and withdrawals). */
  public static final UUID CASH_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

  /** Collects transfer fees. */
  public static final UUID FEES_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");

  private SystemAccounts() {}
}
