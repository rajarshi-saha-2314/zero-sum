package com.zerosum.ledger.domain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Compares ledger-derived balances with account-service's balances. Pure logic, no I/O.
 *
 * @param accountsChecked every account known to either side
 * @param ledgerTotal sum over all ledger balances; zero for a healthy double-entry ledger
 */
public record BalanceComparison(
    int accountsChecked, BigDecimal ledgerTotal, List<Mismatch> mismatches) {

  /** What account-service reports for one account. */
  public record AccountSnapshot(UUID accountId, String accountNumber, BigDecimal balance) {}

  /**
   * @param accountBalance null if account-service doesn't know the account
   * @param difference ledger minus account-service
   */
  public record Mismatch(
      UUID accountId,
      String accountNumber,
      BigDecimal ledgerBalance,
      BigDecimal accountBalance,
      BigDecimal difference) {}

  public static BalanceComparison of(
      Map<UUID, BigDecimal> ledgerBalances, List<AccountSnapshot> accounts) {
    Map<UUID, AccountSnapshot> byId = new HashMap<>();
    accounts.forEach(a -> byId.put(a.accountId(), a));
    Set<UUID> all = new HashSet<>(byId.keySet());
    all.addAll(ledgerBalances.keySet());

    List<Mismatch> mismatches = new ArrayList<>();
    for (UUID id : all) {
      BigDecimal ledger = ledgerBalances.getOrDefault(id, BigDecimal.ZERO);
      AccountSnapshot account = byId.get(id);
      BigDecimal actual = account == null ? null : account.balance();
      BigDecimal comparable = actual == null ? BigDecimal.ZERO : actual;
      // An account the ledger has never seen is fine if its balance is zero (just opened).
      boolean matches =
          ledger.compareTo(comparable) == 0 && (actual != null || ledger.signum() == 0);
      if (!matches) {
        mismatches.add(
            new Mismatch(
                id,
                account == null ? null : account.accountNumber(),
                ledger,
                actual,
                ledger.subtract(comparable)));
      }
    }
    mismatches.sort(Comparator.comparing(Mismatch::accountId));
    BigDecimal total = ledgerBalances.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    return new BalanceComparison(all.size(), total, List.copyOf(mismatches));
  }

  /**
   * Keeps only mismatches also present in {@code earlier}: a difference caused by a transfer in
   * flight disappears between the two passes, a real one doesn't.
   */
  public BalanceComparison confirmedBy(BalanceComparison earlier) {
    Set<UUID> before = new HashSet<>();
    earlier.mismatches().forEach(m -> before.add(m.accountId()));
    return new BalanceComparison(
        accountsChecked,
        ledgerTotal,
        mismatches.stream().filter(m -> before.contains(m.accountId())).toList());
  }
}
