package com.zerosum.account.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.zerosum.account.controller.dto.AccountDtos.AccountResponse;
import com.zerosum.account.controller.dto.InternalDtos.AccountBalance;
import com.zerosum.account.support.IntegrationTest;
import com.zerosum.common.account.SystemAccounts;
import com.zerosum.common.ledger.JournalEntryRequest;
import com.zerosum.common.money.Money;
import com.zerosum.web.security.CurrentUser;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class LedgerPostingIT extends IntegrationTest {

  @Autowired private AccountService accounts;

  @AfterEach
  void ledgerBackUp() {
    ledger.setDown(false);
  }

  @Test
  void depositAndWithdrawalPostTheirEntries() {
    CurrentUser owner = newCustomer();
    AccountResponse account = openAccount(owner, null);
    UUID depositKey = UUID.randomUUID();
    UUID withdrawalKey = UUID.randomUUID();

    balanceService.deposit(owner, account.id(), Money.inr("300.00"), depositKey);
    balanceService.withdraw(owner, account.id(), Money.inr("120.00"), withdrawalKey);

    assertThat(ledger.withReference("DEPOSIT:" + depositKey))
        .containsExactly(
            JournalEntryRequest.deposit(depositKey, account.id(), Money.inr("300.00")));
    assertThat(ledger.withReference("WITHDRAWAL:" + withdrawalKey))
        .containsExactly(
            JournalEntryRequest.withdrawal(withdrawalKey, account.id(), Money.inr("120.00")));
  }

  @Test
  void ledgerOutageDoesNotFailTheDepositAndARetryResendsTheEntry() {
    CurrentUser owner = newCustomer();
    AccountResponse account = openAccount(owner, null);
    UUID key = UUID.randomUUID();

    ledger.setDown(true);
    balanceService.deposit(owner, account.id(), Money.inr("50.00"), key);
    assertThat(balanceOf(account.id())).isEqualTo(Money.inr("50.00"));
    assertThat(ledger.withReference("DEPOSIT:" + key)).isEmpty();

    ledger.setDown(false);
    balanceService.deposit(owner, account.id(), Money.inr("50.00"), key); // client retry

    assertThat(balanceOf(account.id())).isEqualTo(Money.inr("50.00")); // money moved once
    assertThat(ledger.withReference("DEPOSIT:" + key)).hasSize(1);
  }

  @Test
  void balancesListIncludesSystemAccounts() {
    CurrentUser owner = newCustomer();
    AccountResponse account = openAccount(owner, "75.00");

    assertThat(accounts.allBalances())
        .extracting(AccountBalance::id)
        .contains(SystemAccounts.CASH_ID, SystemAccounts.FEES_ID, account.id());
    assertThat(accounts.allBalances())
        .filteredOn(b -> b.id().equals(account.id()))
        .singleElement()
        .satisfies(b -> assertThat(b.balance()).isEqualByComparingTo("75.00"));
  }
}
