package com.zerosum.account.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zerosum.account.domain.Account;
import com.zerosum.account.domain.AccountStatus;
import com.zerosum.account.domain.AccountType;
import com.zerosum.account.support.IntegrationTest;
import com.zerosum.common.account.SystemAccounts;
import com.zerosum.common.exception.ErrorCode;
import com.zerosum.common.exception.ZeroSumException;
import com.zerosum.common.money.Money;
import com.zerosum.web.security.CurrentUser;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

class AccountPersistenceIT extends IntegrationTest {

  @Autowired private JdbcTemplate jdbc;

  @Test
  void flywaySeedsTheSystemAccounts() {
    Account cash = accountRepository.findById(SystemAccounts.CASH_ID).orElseThrow();
    Account fees = accountRepository.findById(SystemAccounts.FEES_ID).orElseThrow();
    assertThat(cash.getAccountNumber()).isEqualTo("CASH-0000");
    assertThat(fees.getAccountNumber()).isEqualTo("FEES-0000");
    assertThat(cash.getType()).isEqualTo(AccountType.SYSTEM);
  }

  @Test
  void databaseRejectsNegativeCustomerBalanceEvenIfCodeIsBypassed() {
    UUID accountId = openAccount(newCustomer(), null).id();
    assertThatThrownBy(
            () -> jdbc.update("UPDATE accounts SET balance = -1 WHERE id = ?", accountId))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("balance_non_negative");
  }

  @Test
  void staleWriteIsRejectedByVersionCheck() {
    UUID accountId = openAccount(newCustomer(), null).id();
    // Two independent reads, as two concurrent requests would see the row.
    Account first = accountRepository.findById(accountId).orElseThrow();
    Account second = accountRepository.findById(accountId).orElseThrow();

    first.changeStatus(AccountStatus.FROZEN);
    accountRepository.saveAndFlush(first);

    second.changeStatus(AccountStatus.CLOSED);
    assertThatThrownBy(() -> accountRepository.saveAndFlush(second))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    assertThat(accountRepository.findById(accountId).orElseThrow().getStatus())
        .isEqualTo(AccountStatus.FROZEN);
  }

  @Test
  void frozenAccountCannotWithdraw() {
    CurrentUser owner = newCustomer();
    UUID accountId = openAccount(owner, "100.00").id();
    accountService.changeStatus(accountId, AccountStatus.FROZEN);

    assertThatThrownBy(
            () -> balanceService.withdraw(owner, accountId, Money.inr("1.00"), UUID.randomUUID()))
        .isInstanceOf(ZeroSumException.class)
        .extracting(e -> ((ZeroSumException) e).errorCode())
        .isEqualTo(ErrorCode.ACCOUNT_NOT_ACTIVE);
    assertThat(balanceOf(accountId)).isEqualTo(Money.inr("100.00"));
  }

  @Test
  void depositsLeaveTheSumOfAllBalancesUnchangedBecauseCashMirrorsThem() {
    BigDecimal sumBefore = accountRepository.sumOfAllBalances();
    CurrentUser owner = newCustomer();
    openAccount(owner, "250.00");
    openAccount(owner, "750.00");
    assertThat(accountRepository.sumOfAllBalances()).isEqualByComparingTo(sumBefore);
  }
}
