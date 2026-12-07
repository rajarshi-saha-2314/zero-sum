package com.zerosum.ledger.client;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** What ledger-service needs from account-service. Throws {@code RemoteCallException}. */
public interface AccountClient {

  /** Every account's current balance (service token). */
  List<AccountBalance> allBalances();

  /**
   * Reads the account with the user's own token, so account-service decides ownership; throws a
   * rejected {@code RemoteCallException} (ACCOUNT_NOT_FOUND) if it isn't theirs.
   */
  void requireOwnAccount(UUID accountId, String userToken);

  record AccountBalance(
      UUID id, String accountNumber, String type, BigDecimal balance, String currency) {}
}
