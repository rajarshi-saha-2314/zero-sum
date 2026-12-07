package com.zerosum.ledger.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.zerosum.ledger.domain.BalanceComparison.AccountSnapshot;
import com.zerosum.ledger.domain.BalanceComparison.Mismatch;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class BalanceComparisonTest {

  private final UUID cash = UUID.randomUUID();
  private final UUID alice = UUID.randomUUID();
  private final UUID bob = UUID.randomUUID();

  private static BigDecimal bd(String v) {
    return new BigDecimal(v);
  }

  private AccountSnapshot snap(UUID id, String balance) {
    return new AccountSnapshot(id, "ZS-" + id.toString().substring(0, 4), bd(balance));
  }

  @Test
  void agreeingBooksHaveNoMismatches() {
    BalanceComparison result =
        BalanceComparison.of(
            Map.of(cash, bd("-100.00"), alice, bd("100.00")),
            List.of(snap(cash, "-100.00"), snap(alice, "100.0"), snap(bob, "0.00")));

    assertThat(result.mismatches()).isEmpty();
    assertThat(result.accountsChecked()).isEqualTo(3); // bob: opened, never used
    assertThat(result.ledgerTotal()).isEqualByComparingTo("0");
  }

  @Test
  void differencesAreReportedFromBothSides() {
    UUID ghost = UUID.randomUUID();
    BalanceComparison result =
        BalanceComparison.of(
            Map.of(cash, bd("-100.00"), alice, bd("100.00"), ghost, bd("0.00")),
            List.of(snap(cash, "-100.00"), snap(alice, "90.00"), snap(bob, "25.00")));

    assertThat(result.mismatches())
        .extracting(Mismatch::accountId, Mismatch::difference)
        .containsExactlyInAnyOrder(
            org.assertj.core.groups.Tuple.tuple(alice, bd("10.00")), // ledger says 10 more
            org.assertj.core.groups.Tuple.tuple(bob, bd("-25.00"))); // money with no entry
  }

  @Test
  void accountUnknownToAccountServiceIsAMismatch() {
    UUID unknown = UUID.randomUUID();
    BalanceComparison result =
        BalanceComparison.of(
            Map.of(unknown, bd("5.00"), cash, bd("-5.00")), List.of(snap(cash, "-5.00")));

    assertThat(result.mismatches())
        .singleElement()
        .satisfies(
            m -> {
              assertThat(m.accountId()).isEqualTo(unknown);
              assertThat(m.accountBalance()).isNull();
              assertThat(m.accountNumber()).isNull();
            });
  }

  @Test
  void recheckKeepsOnlyPersistentMismatches() {
    BalanceComparison first =
        BalanceComparison.of(
            Map.of(alice, bd("100.00"), bob, bd("0.00")),
            List.of(snap(alice, "90.00"), snap(bob, "10.00")));
    BalanceComparison second =
        BalanceComparison.of(
            Map.of(alice, bd("100.00"), bob, bd("10.00"), cash, bd("1.00")),
            List.of(snap(alice, "90.00"), snap(bob, "10.00"), snap(cash, "0.00")));

    // bob settled (transfer in flight), cash differs only in the second pass: neither confirmed.
    assertThat(second.confirmedBy(first).mismatches())
        .extracting(Mismatch::accountId)
        .containsExactly(alice);
  }
}
