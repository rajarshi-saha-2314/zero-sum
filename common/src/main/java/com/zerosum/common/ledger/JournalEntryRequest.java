package com.zerosum.common.ledger;

import com.zerosum.common.account.SystemAccounts;
import com.zerosum.common.money.Money;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A journal entry to record in ledger-service. The factory methods are the single place that
 * defines what each business event posts, so account-service, payment-service and the ledger can
 * never disagree about it.
 *
 * @param reference unique per business event; recording the same reference twice is a no-op
 */
public record JournalEntryRequest(
    String reference, EntryType type, String currency, String description, List<Line> lines) {

  public record Line(UUID accountId, Direction direction, BigDecimal amount) {}

  /** Transfer of X with fee F: debit source X+F, credit destination X, credit FEES F. */
  public static JournalEntryRequest transfer(
      UUID transferId, UUID sourceAccountId, UUID destinationAccountId, Money amount, Money fee) {
    List<Line> lines = new ArrayList<>();
    lines.add(new Line(sourceAccountId, Direction.DEBIT, amount.plus(fee).amount()));
    lines.add(new Line(destinationAccountId, Direction.CREDIT, amount.amount()));
    if (fee.isPositive()) { // lines must be positive: no FEES line for a free transfer
      lines.add(new Line(SystemAccounts.FEES_ID, Direction.CREDIT, fee.amount()));
    }
    return new JournalEntryRequest(
        "TRANSFER:" + transferId, EntryType.TRANSFER, code(amount), "Transfer", List.copyOf(lines));
  }

  /** Deposit of D: cash comes into the bank (debit CASH), the customer is owed D (credit). */
  public static JournalEntryRequest deposit(UUID idempotencyKey, UUID accountId, Money amount) {
    return new JournalEntryRequest(
        "DEPOSIT:" + idempotencyKey,
        EntryType.DEPOSIT,
        code(amount),
        "Cash deposit",
        List.of(
            new Line(SystemAccounts.CASH_ID, Direction.DEBIT, amount.amount()),
            new Line(accountId, Direction.CREDIT, amount.amount())));
  }

  /** Withdrawal of W: the customer's balance goes down (debit), cash leaves (credit CASH). */
  public static JournalEntryRequest withdrawal(UUID idempotencyKey, UUID accountId, Money amount) {
    return new JournalEntryRequest(
        "WITHDRAWAL:" + idempotencyKey,
        EntryType.WITHDRAWAL,
        code(amount),
        "Cash withdrawal",
        List.of(
            new Line(accountId, Direction.DEBIT, amount.amount()),
            new Line(SystemAccounts.CASH_ID, Direction.CREDIT, amount.amount())));
  }

  private static String code(Money money) {
    return money.currency().getCurrencyCode();
  }
}
