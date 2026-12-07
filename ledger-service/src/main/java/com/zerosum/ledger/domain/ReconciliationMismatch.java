package com.zerosum.ledger.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.math.BigDecimal;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.springframework.data.domain.Persistable;

@Entity
@Immutable
@Table(name = "reconciliation_mismatches")
public class ReconciliationMismatch implements Persistable<UUID> {

  @Id private UUID id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "report_id", nullable = false)
  private ReconciliationReport report;

  @Column(name = "account_id", nullable = false)
  private UUID accountId;

  @Column(name = "account_number")
  private String accountNumber;

  @Column(name = "ledger_balance", nullable = false, precision = 19, scale = 2)
  private BigDecimal ledgerBalance;

  @Column(name = "account_balance", precision = 19, scale = 2)
  private BigDecimal accountBalance;

  @Column(nullable = false, precision = 19, scale = 2)
  private BigDecimal difference;

  @Transient private boolean isNew = true;

  protected ReconciliationMismatch() {}

  ReconciliationMismatch(ReconciliationReport report, BalanceComparison.Mismatch mismatch) {
    this.id = UUID.randomUUID();
    this.report = report;
    this.accountId = mismatch.accountId();
    this.accountNumber = mismatch.accountNumber();
    this.ledgerBalance = mismatch.ledgerBalance();
    this.accountBalance = mismatch.accountBalance();
    this.difference = mismatch.difference();
  }

  @PostLoad
  @PostPersist
  void markNotNew() {
    this.isNew = false;
  }

  @Override
  public UUID getId() {
    return id;
  }

  @Override
  public boolean isNew() {
    return isNew;
  }

  public UUID getAccountId() {
    return accountId;
  }

  public String getAccountNumber() {
    return accountNumber;
  }

  public BigDecimal getLedgerBalance() {
    return ledgerBalance;
  }

  public BigDecimal getAccountBalance() {
    return accountBalance;
  }

  public BigDecimal getDifference() {
    return difference;
  }
}
