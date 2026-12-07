package com.zerosum.account.controller.dto;

import com.zerosum.account.domain.Account;
import com.zerosum.account.domain.AccountStatus;
import com.zerosum.account.domain.AccountType;
import com.zerosum.account.domain.OperationType;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.util.UUID;

/** Bodies for /internal/v1/accounts (service-to-service only). */
public final class InternalDtos {

  private InternalDtos() {}

  public record AccountLookupResponse(
      UUID id,
      String accountNumber,
      UUID customerId,
      AccountType type,
      AccountStatus status,
      String currency) {

    public static AccountLookupResponse from(Account account) {
      return new AccountLookupResponse(
          account.getId(),
          account.getAccountNumber(),
          account.getCustomerId(),
          account.getType(),
          account.getStatus(),
          account.getBalance().currency().getCurrencyCode());
    }
  }

  /** One account's current balance, for ledger reconciliation. */
  public record AccountBalance(
      UUID id, String accountNumber, AccountType type, BigDecimal balance, String currency) {

    public static AccountBalance from(Account account) {
      return new AccountBalance(
          account.getId(),
          account.getAccountNumber(),
          account.getType(),
          account.getBalance().amount(),
          account.getBalance().currency().getCurrencyCode());
    }
  }

  /**
   * One transfer step. {@code operationId} makes it idempotent: the caller reuses it on retry.
   *
   * @param fee only for debit/reverse-debit: charged on top of the amount and routed to FEES-0000
   * @param requestedBy for debit: the customer who initiated the transfer; must own the account
   */
  public record OperationRequest(
      @NotNull UUID operationId,
      @NotNull UUID transferId,
      @NotNull @Positive @Digits(integer = 17, fraction = 2) BigDecimal amount,
      @PositiveOrZero @Digits(integer = 17, fraction = 2) BigDecimal fee,
      UUID requestedBy) {

    public BigDecimal feeOrZero() {
      return fee == null ? BigDecimal.ZERO : fee;
    }
  }

  /**
   * @param amount total moved for this step (for DEBIT: amount + fee)
   * @param replayed true if this operation id had already been applied and nothing changed now
   */
  public record OperationResponse(
      UUID operationId,
      UUID transferId,
      UUID accountId,
      OperationType type,
      BigDecimal amount,
      boolean replayed) {}
}
