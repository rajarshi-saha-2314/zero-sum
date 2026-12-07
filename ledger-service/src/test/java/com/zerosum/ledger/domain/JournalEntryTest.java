package com.zerosum.ledger.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zerosum.common.exception.ErrorCode;
import com.zerosum.common.exception.ZeroSumException;
import com.zerosum.common.ledger.Direction;
import com.zerosum.common.ledger.EntryType;
import com.zerosum.common.ledger.JournalEntryRequest;
import com.zerosum.common.ledger.JournalEntryRequest.Line;
import com.zerosum.common.money.Money;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class JournalEntryTest {

  private final UUID a = UUID.randomUUID();
  private final UUID b = UUID.randomUUID();

  private static JournalEntryRequest entry(Line... lines) {
    return new JournalEntryRequest(
        "REF:" + UUID.randomUUID(), EntryType.TRANSFER, "INR", "t", List.of(lines));
  }

  private static Line line(UUID account, Direction direction, String amount) {
    return new Line(account, direction, new BigDecimal(amount));
  }

  private static void assertRejected(JournalEntryRequest request, ErrorCode code) {
    assertThatThrownBy(() -> JournalEntry.create(request))
        .isInstanceOfSatisfying(
            ZeroSumException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
  }

  @Test
  void balancedEntryIsAcceptedWithLinesInOrder() {
    JournalEntry entry =
        JournalEntry.create(
            JournalEntryRequest.transfer(
                UUID.randomUUID(), a, b, Money.inr("1000.00"), Money.inr("2.00")));

    assertThat(entry.getLines()).hasSize(3);
    assertThat(entry.getLines()).extracting(EntryLine::getLineNo).containsExactly(1, 2, 3);
    assertThat(entry.getLines().get(0).getDirection()).isEqualTo(Direction.DEBIT);
  }

  @Test
  void debitsMustEqualCredits() {
    assertRejected(
        entry(line(a, Direction.DEBIT, "100.00"), line(b, Direction.CREDIT, "99.99")),
        ErrorCode.UNBALANCED_ENTRY);
    // Two credits and no debit: money out of nowhere.
    assertRejected(
        entry(line(a, Direction.CREDIT, "10.00"), line(b, Direction.CREDIT, "10.00")),
        ErrorCode.UNBALANCED_ENTRY);
  }

  @Test
  void needsAtLeastTwoLines() {
    assertRejected(entry(line(a, Direction.DEBIT, "10.00")), ErrorCode.UNBALANCED_ENTRY);
    assertRejected(entry(), ErrorCode.UNBALANCED_ENTRY);
  }

  @Test
  void linesMustBePositiveWholePaise() {
    assertRejected(
        entry(line(a, Direction.DEBIT, "0.00"), line(b, Direction.CREDIT, "0.00")),
        ErrorCode.VALIDATION_FAILED);
    assertRejected(
        entry(line(a, Direction.DEBIT, "-5.00"), line(b, Direction.CREDIT, "-5.00")),
        ErrorCode.VALIDATION_FAILED);
    assertRejected(
        entry(line(a, Direction.DEBIT, "1.005"), line(b, Direction.CREDIT, "1.005")),
        ErrorCode.VALIDATION_FAILED);
    assertRejected(
        entry(line(null, Direction.DEBIT, "1.00"), line(b, Direction.CREDIT, "1.00")),
        ErrorCode.VALIDATION_FAILED);
  }

  @Test
  void needsReferenceTypeAndCurrency() {
    List<Line> ok = List.of(line(a, Direction.DEBIT, "1.00"), line(b, Direction.CREDIT, "1.00"));
    assertRejected(
        new JournalEntryRequest(" ", EntryType.DEPOSIT, "INR", null, ok),
        ErrorCode.VALIDATION_FAILED);
    assertRejected(
        new JournalEntryRequest("R", null, "INR", null, ok), ErrorCode.VALIDATION_FAILED);
    assertRejected(
        new JournalEntryRequest("R", EntryType.DEPOSIT, "XYZ", null, ok),
        ErrorCode.VALIDATION_FAILED);
  }

  @Test
  void matchesOnlyTheSameLines() {
    JournalEntryRequest request =
        JournalEntryRequest.deposit(UUID.randomUUID(), a, Money.inr("5.00"));
    JournalEntry stored = JournalEntry.create(request);

    assertThat(stored.matches(request)).isTrue();
    // Same amount written with a different scale is still the same event.
    assertThat(
            stored.matches(
                new JournalEntryRequest(
                    request.reference(),
                    request.type(),
                    "INR",
                    null,
                    request.lines().stream()
                        .map(l -> new Line(l.accountId(), l.direction(), new BigDecimal("5")))
                        .toList())))
        .isTrue();
    assertThat(stored.matches(JournalEntryRequest.deposit(UUID.randomUUID(), a, Money.inr("6.00"))))
        .isFalse();
    assertThat(stored.matches(JournalEntryRequest.deposit(UUID.randomUUID(), b, Money.inr("5.00"))))
        .isFalse();
  }
}
