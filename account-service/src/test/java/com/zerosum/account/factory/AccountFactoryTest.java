package com.zerosum.account.factory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.zerosum.account.domain.Account;
import com.zerosum.account.domain.AccountStatus;
import com.zerosum.account.domain.AccountType;
import com.zerosum.account.repository.AccountRepository;
import com.zerosum.common.exception.ZeroSumException;
import com.zerosum.common.money.Money;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AccountFactoryTest {

  private AccountRepository repository;
  private AccountFactory factory;

  @BeforeEach
  void setUp() {
    repository = mock(AccountRepository.class);
    when(repository.existsByAccountNumber(anyString())).thenReturn(false);
    AccountProperties properties =
        new AccountProperties(
            Map.of(
                AccountType.SAVINGS, new BigDecimal("100000.00"),
                AccountType.CURRENT, new BigDecimal("500000.00"),
                AccountType.PREMIUM, new BigDecimal("1000000.00")));
    factory = new AccountFactory(repository, properties);
  }

  @Test
  void opensActiveZeroBalanceInrAccount() {
    UUID customerId = UUID.randomUUID();
    Account account = factory.open(customerId, AccountType.PREMIUM);

    assertThat(account.getType()).isEqualTo(AccountType.PREMIUM);
    assertThat(account.getStatus()).isEqualTo(AccountStatus.ACTIVE);
    assertThat(account.getBalance()).isEqualTo(Money.inr("0.00"));
    assertThat(account.isOwnedBy(customerId)).isTrue();
    assertThat(account.getAccountNumber()).matches("ZS\\d{10}");
  }

  @Test
  void retriesWhenGeneratedAccountNumberIsTaken() {
    when(repository.existsByAccountNumber(anyString())).thenReturn(true, true, false);
    assertThat(factory.open(UUID.randomUUID(), AccountType.SAVINGS).getAccountNumber())
        .startsWith("ZS");
  }

  @Test
  void customersCannotOpenSystemAccounts() {
    assertThatThrownBy(() -> factory.open(UUID.randomUUID(), AccountType.SYSTEM))
        .isInstanceOf(ZeroSumException.class);
  }

  @Test
  void enforcesPerTypeTransactionLimits() {
    assertThatCode(() -> factory.checkTransactionLimit(AccountType.SAVINGS, Money.inr("100000.00")))
        .doesNotThrowAnyException();
    assertThatThrownBy(
            () -> factory.checkTransactionLimit(AccountType.SAVINGS, Money.inr("100000.01")))
        .isInstanceOf(ZeroSumException.class)
        .hasMessageContaining("SAVINGS");
    assertThatCode(() -> factory.checkTransactionLimit(AccountType.PREMIUM, Money.inr("999999.99")))
        .doesNotThrowAnyException();
    assertThatCode(
            () -> factory.checkTransactionLimit(AccountType.SYSTEM, Money.inr("99999999.00")))
        .doesNotThrowAnyException();
  }
}
