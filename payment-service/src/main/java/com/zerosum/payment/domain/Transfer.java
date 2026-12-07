package com.zerosum.payment.domain;

import com.zerosum.common.exception.ErrorCode;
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
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Currency;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A money transfer and its progress through {@link TransferStatus}. */
@Entity
@Table(name = "transfers")
public class Transfer {

  @Id private UUID id;

  @Column(name = "initiated_by", nullable = false)
  private UUID initiatedBy;

  @Column(name = "source_account_id", nullable = false)
  private UUID sourceAccountId;

  @Column(name = "source_customer_id", nullable = false)
  private UUID sourceCustomerId;

  @Column(name = "destination_account_id", nullable = false)
  private UUID destinationAccountId;

  @Column(name = "destination_customer_id", nullable = false)
  private UUID destinationCustomerId;

  @Column(nullable = false, precision = 19, scale = 2)
  private BigDecimal amount;

  @Column(nullable = false, precision = 19, scale = 2)
  private BigDecimal fee;

  @JdbcTypeCode(SqlTypes.CHAR)
  @Column(nullable = false, length = 3)
  private String currency;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private TransferType type;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private TransferStatus status;

  @Column(name = "failure_code")
  private String failureCode;

  @Version private Long version;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  protected Transfer() {}

  public Transfer(
      UUID initiatedBy,
      UUID sourceAccountId,
      UUID destinationAccountId,
      UUID destinationCustomerId,
      Money amount,
      Money fee,
      TransferType type) {
    this.id = UUID.randomUUID();
    this.initiatedBy = initiatedBy;
    this.sourceAccountId = sourceAccountId;
    this.sourceCustomerId = initiatedBy; // only the owner can send from an account
    this.destinationAccountId = destinationAccountId;
    this.destinationCustomerId = destinationCustomerId;
    this.amount = amount.amount();
    this.fee = fee.amount();
    this.currency = amount.currency().getCurrencyCode();
    this.type = type;
    this.status = TransferStatus.PENDING;
    this.createdAt = Instant.now();
    this.updatedAt = this.createdAt;
  }

  public void markDebited() {
    moveTo(TransferStatus.DEBITED);
  }

  public void markCredited() {
    moveTo(TransferStatus.CREDITED);
  }

  public void markCompleted() {
    moveTo(TransferStatus.COMPLETED);
  }

  /** The debit was definitively refused: no money moved, nothing to undo. */
  public void fail(ErrorCode reason) {
    moveTo(TransferStatus.FAILED);
    this.failureCode = reason.name();
  }

  /** Something went wrong after (or possibly during) the debit: it must be reversed. */
  public void startCompensation(ErrorCode reason) {
    moveTo(TransferStatus.COMPENSATING);
    this.failureCode = reason.name();
  }

  /** The debit has been reversed; the reason recorded by startCompensation is kept. */
  public void markCompensated() {
    moveTo(TransferStatus.FAILED);
  }

  /**
   * Deterministic id per transfer step, so a retried step reuses the same id and account-service
   * applies it at most once.
   */
  public UUID operationId(String step) {
    return UUID.nameUUIDFromBytes((id + ":" + step).getBytes(StandardCharsets.UTF_8));
  }

  public boolean isVisibleTo(UUID customerId) {
    return sourceCustomerId.equals(customerId) || destinationCustomerId.equals(customerId);
  }

  private void moveTo(TransferStatus next) {
    if (!status.canMoveTo(next)) {
      throw new IllegalStateException(
          "Transfer " + id + " cannot move from " + status + " to " + next);
    }
    this.status = next;
  }

  @PreUpdate
  void touch() {
    this.updatedAt = Instant.now();
  }

  public UUID getId() {
    return id;
  }

  public UUID getInitiatedBy() {
    return initiatedBy;
  }

  public UUID getSourceAccountId() {
    return sourceAccountId;
  }

  public UUID getSourceCustomerId() {
    return sourceCustomerId;
  }

  public UUID getDestinationAccountId() {
    return destinationAccountId;
  }

  public UUID getDestinationCustomerId() {
    return destinationCustomerId;
  }

  public Money getAmount() {
    return Money.of(amount, Currency.getInstance(currency));
  }

  public Money getFee() {
    return Money.of(fee, Currency.getInstance(currency));
  }

  public TransferType getType() {
    return type;
  }

  public TransferStatus getStatus() {
    return status;
  }

  public String getFailureCode() {
    return failureCode;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public Instant getUpdatedAt() {
    return updatedAt;
  }
}
