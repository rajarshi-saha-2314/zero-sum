package com.zerosum.account.domain;

import com.zerosum.common.exception.ErrorCode;
import com.zerosum.common.exception.ZeroSumException;
import com.zerosum.common.money.Money;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Currency;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * A bank account. Balance rules live here (rich domain model), so no caller can move money without
 * going through {@link #debit} / {@link #credit}.
 *
 * <p>Naming follows a bank statement: <b>debit</b> takes money out of the account, <b>credit</b>
 * puts money in. The ledger uses the same convention.
 *
 * <p>Create new accounts through {@code AccountFactory}, not the constructor directly.
 */
@Entity
@Table(name = "accounts")
public class Account {

  @Id private UUID id;

  @Column(name = "account_number", nullable = false, unique = true)
  private String accountNumber;

  /** Null only for SYSTEM accounts. Stored as an id, not a relation: we never need the Customer. */
  @Column(name = "customer_id")
  private UUID customerId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private AccountType type;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private AccountStatus status;

  @JdbcTypeCode(SqlTypes.CHAR)
  @Column(nullable = false, length = 3)
  private String currency;

  @Column(nullable = false, precision = 19, scale = 2)
  private BigDecimal balance;

  /**
   * Optimistic lock: Hibernate adds {@code WHERE version = ?} to every UPDATE and fails if another
   * transaction changed the row first. A null version also tells Spring Data the entity is new.
   */
  @Version private Long version;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  protected Account() {}

  public Account(
      UUID id, String accountNumber, UUID customerId, AccountType type, Currency currency) {
    this.id = id;
    this.accountNumber = accountNumber;
    this.customerId = customerId;
    this.type = type;
    this.status = AccountStatus.ACTIVE;
    this.currency = currency.getCurrencyCode();
    this.balance = Money.zero(currency).amount();
    this.createdAt = Instant.now();
    this.updatedAt = this.createdAt;
  }

  /** Takes money out. Customer accounts can't go below zero; system accounts can. */
  public void debit(Money amount) {
    validateAmount(amount);
    requireActive();
    Money newBalance = getBalance().minus(amount);
    if (newBalance.isNegative() && !isSystem()) {
      throw new ZeroSumException(
          ErrorCode.INSUFFICIENT_FUNDS, "Insufficient funds in account " + accountNumber);
    }
    this.balance = newBalance.amount();
  }

  /** Puts money in. */
  public void credit(Money amount) {
    validateAmount(amount);
    requireActive();
    this.balance = getBalance().plus(amount).amount();
  }

  /**
   * Gives back money from a debit the bank itself is undoing (saga compensation). Deliberately
   * skips the ACTIVE check: if the customer's account was frozen mid-transfer, they must still get
   * their money back, otherwise compensation could fail and money would be stuck.
   */
  public void refundReversal(Money amount) {
    validateAmount(amount);
    this.balance = getBalance().plus(amount).amount();
  }

  public void changeStatus(AccountStatus newStatus) {
    if (isSystem()) {
      throw new ZeroSumException(
          ErrorCode.VALIDATION_FAILED, "System account status cannot be changed");
    }
    this.status = newStatus;
  }

  public boolean isOwnedBy(UUID customerId) {
    return this.customerId != null && this.customerId.equals(customerId);
  }

  public boolean isSystem() {
    return type == AccountType.SYSTEM;
  }

  private void requireActive() {
    if (status != AccountStatus.ACTIVE) {
      throw new ZeroSumException(
          ErrorCode.ACCOUNT_NOT_ACTIVE, "Account " + accountNumber + " is " + status);
    }
  }

  private void validateAmount(Money amount) {
    if (!amount.currency().getCurrencyCode().equals(currency)) {
      throw new ZeroSumException(
          ErrorCode.CURRENCY_MISMATCH,
          "Account " + accountNumber + " holds " + currency + ", not " + amount.currency());
    }
    if (!amount.isPositive()) {
      throw new ZeroSumException(ErrorCode.VALIDATION_FAILED, "Amount must be positive");
    }
  }

  @PreUpdate
  void touch() {
    this.updatedAt = Instant.now();
  }

  public UUID getId() {
    return id;
  }

  public String getAccountNumber() {
    return accountNumber;
  }

  public UUID getCustomerId() {
    return customerId;
  }

  public AccountType getType() {
    return type;
  }

  public AccountStatus getStatus() {
    return status;
  }

  public Money getBalance() {
    return Money.of(balance, Currency.getInstance(currency));
  }

  public Long getVersion() {
    return version;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public Instant getUpdatedAt() {
    return updatedAt;
  }
}
