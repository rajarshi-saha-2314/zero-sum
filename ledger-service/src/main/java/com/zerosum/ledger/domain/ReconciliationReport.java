package com.zerosum.ledger.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/** One reconciliation run: ledger-derived balances compared with account-service's balances. */
@Entity
@Table(name = "reconciliation_reports")
public class ReconciliationReport implements Persistable<UUID> {

  @Id private UUID id;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private ReconciliationStatus status;

  @Column(name = "triggered_by", nullable = false, updatable = false)
  private String triggeredBy;

  @Column(name = "started_at", nullable = false, updatable = false)
  private Instant startedAt;

  @Column(name = "finished_at")
  private Instant finishedAt;

  @Column(name = "accounts_checked")
  private Integer accountsChecked;

  @Column(name = "mismatch_count")
  private Integer mismatchCount;

  @Column(name = "ledger_total", precision = 19, scale = 2)
  private BigDecimal ledgerTotal;

  @OneToMany(mappedBy = "report", cascade = CascadeType.PERSIST)
  private List<ReconciliationMismatch> mismatches = new ArrayList<>();

  @Transient private boolean isNew = true;

  protected ReconciliationReport() {}

  public ReconciliationReport(String triggeredBy) {
    this.id = UUID.randomUUID();
    this.status = ReconciliationStatus.RUNNING;
    this.triggeredBy = triggeredBy;
    this.startedAt = Instant.now();
  }

  public void complete(
      int accountsChecked, BigDecimal ledgerTotal, List<BalanceComparison.Mismatch> found) {
    for (BalanceComparison.Mismatch mismatch : found) {
      mismatches.add(new ReconciliationMismatch(this, mismatch));
    }
    this.accountsChecked = accountsChecked;
    this.ledgerTotal = ledgerTotal;
    this.mismatchCount = found.size();
    this.status = ReconciliationStatus.COMPLETED;
    this.finishedAt = Instant.now();
  }

  public void fail() {
    this.status = ReconciliationStatus.FAILED;
    this.finishedAt = Instant.now();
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

  public ReconciliationStatus getStatus() {
    return status;
  }

  public String getTriggeredBy() {
    return triggeredBy;
  }

  public Instant getStartedAt() {
    return startedAt;
  }

  public Instant getFinishedAt() {
    return finishedAt;
  }

  public Integer getAccountsChecked() {
    return accountsChecked;
  }

  public Integer getMismatchCount() {
    return mismatchCount;
  }

  public BigDecimal getLedgerTotal() {
    return ledgerTotal;
  }

  public List<ReconciliationMismatch> getMismatches() {
    return Collections.unmodifiableList(mismatches);
  }
}
