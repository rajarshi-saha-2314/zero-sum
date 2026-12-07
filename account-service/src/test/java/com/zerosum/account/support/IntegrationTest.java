package com.zerosum.account.support;

import com.zerosum.account.controller.dto.AccountDtos.AccountResponse;
import com.zerosum.account.domain.AccountType;
import com.zerosum.account.repository.AccountRepository;
import com.zerosum.account.service.AccountService;
import com.zerosum.account.service.AuthService;
import com.zerosum.account.service.BalanceService;
import com.zerosum.common.money.Money;
import com.zerosum.web.security.CurrentUser;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;

/**
 * Base class for integration tests: full Spring context against a real Postgres. Tests share one
 * database, so each creates its own customers (random emails) instead of relying on clean tables.
 */
@SpringBootTest
@Import({TestcontainersConfiguration.class, IntegrationTest.FakeLedger.class})
@ActiveProfiles("test")
public abstract class IntegrationTest {

  @TestConfiguration(proxyBeanMethods = false)
  static class FakeLedger {
    @Bean
    @Primary
    RecordingLedgerClient recordingLedgerClient() {
      return new RecordingLedgerClient();
    }
  }

  @Autowired protected RecordingLedgerClient ledger;

  @Autowired protected AuthService authService;
  @Autowired protected AccountService accountService;
  @Autowired protected BalanceService balanceService;
  @Autowired protected AccountRepository accountRepository;

  protected static final String PASSWORD = "correct-horse-battery";

  protected static String randomEmail() {
    return "user-" + UUID.randomUUID() + "@test.local";
  }

  protected CurrentUser newCustomer() {
    UUID id = authService.register(randomEmail(), PASSWORD, "Test User").customerId();
    return CurrentUser.customer(id);
  }

  protected AccountResponse openAccount(CurrentUser owner, String initialDeposit) {
    AccountResponse account = accountService.open(owner, AccountType.SAVINGS);
    if (initialDeposit != null) {
      balanceService.deposit(owner, account.id(), Money.inr(initialDeposit), UUID.randomUUID());
    }
    return account;
  }

  protected Money balanceOf(UUID accountId) {
    return accountRepository.findById(accountId).orElseThrow().getBalance();
  }
}
