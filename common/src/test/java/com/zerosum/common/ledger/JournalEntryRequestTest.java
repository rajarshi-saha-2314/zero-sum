package com.zerosum.common.ledger;

import static org.assertj.core.api.Assertions.assertThat;

import com.zerosum.common.account.SystemAccounts;
import com.zerosum.common.ledger.JournalEntryRequest.Line;
import com.zerosum.common.money.Money;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class JournalEntryRequestTest {

  private final UUID source = UUID.randomUUID();
  private final UUID destination = UUID.randomUUID();

  private static BigDecimal net(JournalEntryRequest entry) {
    return entry.lines().stream()
        .map(l -> l.direction() == Direction.CREDIT ? l.amount() : l.amount().negate())
        .reduce(BigDecimal.ZERO, BigDecimal::add);
  }

  @Test
  void transferPostsSourceDestinationAndFees() {
    UUID transferId = UUID.randomUUID();
    JournalEntryRequest entry =
        JournalEntryRequest.transfer(
            transferId, source, destination, Money.inr("1000.00"), Money.inr("2.00"));

    assertThat(entry.reference()).isEqualTo("TRANSFER:" + transferId);
    assertThat(entry.type()).isEqualTo(EntryType.TRANSFER);
    assertThat(entry.lines())
        .containsExactly(
            new Line(source, Direction.DEBIT, new BigDecimal("1002.00")),
            new Line(destination, Direction.CREDIT, new BigDecimal("1000.00")),
            new Line(SystemAccounts.FEES_ID, Direction.CREDIT, new BigDecimal("2.00")));
    assertThat(net(entry)).isZero();
  }

  @Test
  void freeTransferHasNoFeesLine() {
    JournalEntryRequest entry =
        JournalEntryRequest.transfer(
            UUID.randomUUID(), source, destination, Money.inr("500.00"), Money.inr("0.00"));

    assertThat(entry.lines()).hasSize(2);
    assertThat(net(entry)).isZero();
  }

  @Test
  void depositAndWithdrawalMirrorCash() {
    UUID key = UUID.randomUUID();
    JournalEntryRequest deposit = JournalEntryRequest.deposit(key, source, Money.inr("100.00"));
    JournalEntryRequest withdrawal =
        JournalEntryRequest.withdrawal(key, source, Money.inr("40.00"));

    assertThat(deposit.reference()).isEqualTo("DEPOSIT:" + key);
    assertThat(deposit.lines())
        .contains(new Line(SystemAccounts.CASH_ID, Direction.DEBIT, new BigDecimal("100.00")));
    assertThat(withdrawal.reference()).isEqualTo("WITHDRAWAL:" + key);
    assertThat(withdrawal.lines())
        .contains(new Line(source, Direction.DEBIT, new BigDecimal("40.00")));
    assertThat(net(deposit)).isZero();
    assertThat(net(withdrawal)).isZero();
  }
}
