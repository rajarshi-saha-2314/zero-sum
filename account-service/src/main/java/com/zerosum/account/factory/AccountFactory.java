package com.zerosum.account.factory;

import com.zerosum.account.domain.Account;
import com.zerosum.account.domain.AccountType;
import com.zerosum.account.repository.AccountRepository;
import com.zerosum.common.exception.ErrorCode;
import com.zerosum.common.exception.ZeroSumException;
import com.zerosum.common.money.Money;
import java.math.BigDecimal;
import java.security.SecureRandom;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Factory pattern: the one place that knows how each account type is created and what rules it
 * carries. Callers ask for "a PREMIUM account for this customer" and never build an {@link Account}
 * or look up limits themselves, so adding a new type touches this class and configuration only.
 */
@Component
public class AccountFactory {

  private static final int MAX_NUMBER_ATTEMPTS = 5;

  private final AccountRepository accounts;
  private final AccountProperties properties;
  private final SecureRandom random = new SecureRandom();

  public AccountFactory(AccountRepository accounts, AccountProperties properties) {
    this.accounts = accounts;
    this.properties = properties;
  }

  public Account open(UUID customerId, AccountType type) {
    if (type == AccountType.SYSTEM) {
      throw new ZeroSumException(
          ErrorCode.VALIDATION_FAILED, "System accounts cannot be opened by customers");
    }
    return new Account(UUID.randomUUID(), newAccountNumber(), customerId, type, Money.INR);
  }

  /** Rejects a single deposit/withdrawal above the account type's limit. System accounts: none. */
  public void checkTransactionLimit(AccountType type, Money amount) {
    if (type == AccountType.SYSTEM) {
      return;
    }
    BigDecimal limit = properties.perTransactionLimit().get(type);
    if (limit == null) {
      throw new IllegalStateException("No per-transaction limit configured for " + type);
    }
    if (amount.isGreaterThan(Money.of(limit, amount.currency()))) {
      throw new ZeroSumException(
          ErrorCode.LIMIT_EXCEEDED,
          "Amount exceeds the " + type + " per-transaction limit of " + limit.toPlainString());
    }
  }

  /** "ZS" + 10 random digits. The UNIQUE constraint is the real guarantee; this just avoids it. */
  private String newAccountNumber() {
    for (int attempt = 0; attempt < MAX_NUMBER_ATTEMPTS; attempt++) {
      String candidate = "ZS%010d".formatted(random.nextLong(10_000_000_000L));
      if (!accounts.existsByAccountNumber(candidate)) {
        return candidate;
      }
    }
    throw new IllegalStateException("Could not generate a unique account number");
  }
}
