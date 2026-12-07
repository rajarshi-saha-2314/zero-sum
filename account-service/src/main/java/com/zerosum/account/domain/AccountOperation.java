package com.zerosum.account.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/** Immutable record of one applied transfer step. See V4__account_operations.sql. */
@Entity
@Table(name = "account_operations")
public class AccountOperation implements Persistable<UUID> {

  @Id
  @Column(name = "operation_id")
  private UUID operationId;

  @Column(name = "transfer_id", nullable = false)
  private UUID transferId;

  @Column(name = "account_id", nullable = false)
  private UUID accountId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private OperationType type;

  @Column(nullable = false, precision = 19, scale = 2)
  private BigDecimal amount;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Transient private boolean isNew = true;

  protected AccountOperation() {}

  public AccountOperation(
      UUID operationId, UUID transferId, UUID accountId, OperationType type, BigDecimal amount) {
    this.operationId = operationId;
    this.transferId = transferId;
    this.accountId = accountId;
    this.type = type;
    this.amount = amount;
    this.createdAt = Instant.now();
  }

  /** Same operation id, but is it really the same request? */
  public boolean matches(UUID accountId, OperationType type, BigDecimal amount) {
    return this.accountId.equals(accountId)
        && this.type == type
        && this.amount.compareTo(amount) == 0;
  }

  @PostLoad
  @PostPersist
  void markNotNew() {
    this.isNew = false;
  }

  @Override
  public UUID getId() {
    return operationId;
  }

  @Override
  public boolean isNew() {
    return isNew;
  }

  public UUID getTransferId() {
    return transferId;
  }

  public UUID getAccountId() {
    return accountId;
  }

  public OperationType getType() {
    return type;
  }

  public BigDecimal getAmount() {
    return amount;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }
}
