package com.zerosum.account.controller.dto;

import com.zerosum.account.domain.Account;
import com.zerosum.account.domain.AccountStatus;
import com.zerosum.account.domain.AccountType;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Request/response bodies for /api/v1/accounts. */
public final class AccountDtos {

  private AccountDtos() {}

  public record OpenAccountRequest(@NotNull AccountType type) {}

  /** Money crosses the API as a decimal number with at most 2 fraction digits, never a float. */
  public record AmountRequest(
      @NotNull @Positive @Digits(integer = 17, fraction = 2) BigDecimal amount) {}

  public record AccountResponse(
      UUID id,
      String accountNumber,
      AccountType type,
      AccountStatus status,
      String currency,
      BigDecimal balance,
      Instant createdAt) {

    public static AccountResponse from(Account account) {
      return new AccountResponse(
          account.getId(),
          account.getAccountNumber(),
          account.getType(),
          account.getStatus(),
          account.getBalance().currency().getCurrencyCode(),
          account.getBalance().amount(),
          account.getCreatedAt());
    }
  }

  public enum BalanceOperation {
    DEPOSIT,
    WITHDRAWAL
  }

  public record BalanceChangeResponse(
      UUID accountId,
      BalanceOperation operation,
      BigDecimal amount,
      BigDecimal balanceAfter,
      String currency,
      Instant processedAt) {}
}
