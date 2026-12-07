package com.zerosum.account.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zerosum.common.exception.ErrorCode;
import com.zerosum.common.exception.ZeroSumException;
import com.zerosum.common.money.Money;
import java.util.Currency;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AccountTest {

  private static Account customerAccount() {
    return new Account(
        UUID.randomUUID(), "ZS0000000001", UUID.randomUUID(), AccountType.SAVINGS, Money.INR);
  }

  private static Account systemAccount() {
    return new Account(UUID.randomUUID(), "CASH-0000", null, AccountType.SYSTEM, Money.INR);
  }

  @Test
  void creditThenDebitUpdatesBalance() {
    Account account = customerAccount();
    account.credit(Money.inr("500.00"));
    account.debit(Money.inr("120.50"));
    assertThat(account.getBalance()).isEqualTo(Money.inr("379.50"));
  }

  @Test
  void customerAccountCannotGoNegative() {
    Account account = customerAccount();
    account.credit(Money.inr("10.00"));
    assertThatThrownBy(() -> account.debit(Money.inr("10.01")))
        .isInstanceOf(ZeroSumException.class)
        .extracting(e -> ((ZeroSumException) e).errorCode())
        .isEqualTo(ErrorCode.INSUFFICIENT_FUNDS);
    assertThat(account.getBalance()).isEqualTo(Money.inr("10.00"));
  }

  @Test
  void debitingTheExactBalanceIsAllowed() {
    Account account = customerAccount();
    account.credit(Money.inr("10.00"));
    account.debit(Money.inr("10.00"));
    assertThat(account.getBalance().isZero()).isTrue();
  }

  @Test
  void systemAccountMayGoNegative() {
    Account cash = systemAccount();
    cash.debit(Money.inr("1000.00"));
    assertThat(cash.getBalance()).isEqualTo(Money.inr("-1000.00"));
  }

  @Test
  void frozenAccountCannotSendOrReceive() {
    Account account = customerAccount();
    account.credit(Money.inr("50.00"));
    account.changeStatus(AccountStatus.FROZEN);
    assertErrorCode(() -> account.debit(Money.inr("1.00")), ErrorCode.ACCOUNT_NOT_ACTIVE);
    assertErrorCode(() -> account.credit(Money.inr("1.00")), ErrorCode.ACCOUNT_NOT_ACTIVE);
  }

  @Test
  void rejectsNonPositiveAndForeignCurrencyAmounts() {
    Account account = customerAccount();
    assertErrorCode(() -> account.credit(Money.inr("0.00")), ErrorCode.VALIDATION_FAILED);
    assertErrorCode(() -> account.credit(Money.inr("-5.00")), ErrorCode.VALIDATION_FAILED);
    assertErrorCode(
        () -> account.credit(Money.of("5.00", Currency.getInstance("USD"))),
        ErrorCode.CURRENCY_MISMATCH);
  }

  @Test
  void systemAccountStatusIsImmutable() {
    assertErrorCode(
        () -> systemAccount().changeStatus(AccountStatus.FROZEN), ErrorCode.VALIDATION_FAILED);
  }

  private static void assertErrorCode(Runnable action, ErrorCode expected) {
    assertThatThrownBy(action::run)
        .isInstanceOf(ZeroSumException.class)
        .extracting(e -> ((ZeroSumException) e).errorCode())
        .isEqualTo(expected);
  }
}
