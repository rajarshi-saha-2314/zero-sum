package com.zerosum.ledger.domain;

import com.zerosum.common.ledger.Direction;
import com.zerosum.common.ledger.JournalEntryRequest;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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

/** One side of a journal entry: an account, DEBIT or CREDIT, and a positive amount. */
@Entity
@Immutable
@Table(name = "entry_lines")
public class EntryLine implements Persistable<UUID> {

  @Id private UUID id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "entry_id", nullable = false, updatable = false)
  private JournalEntry entry;

  @Column(name = "line_no", nullable = false, updatable = false)
  private short lineNo;

  @Column(name = "account_id", nullable = false, updatable = false)
  private UUID accountId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, updatable = false)
  private Direction direction;

  @Column(nullable = false, precision = 19, scale = 2, updatable = false)
  private BigDecimal amount;

  @Transient private boolean isNew = true;

  protected EntryLine() {}

  EntryLine(
      JournalEntry entry, int lineNo, UUID accountId, Direction direction, BigDecimal amount) {
    this.id = UUID.randomUUID();
    this.entry = entry;
    this.lineNo = (short) lineNo;
    this.accountId = accountId;
    this.direction = direction;
    this.amount = amount;
  }

  boolean matches(JournalEntryRequest.Line line) {
    return accountId.equals(line.accountId())
        && direction == line.direction()
        && amount.compareTo(line.amount()) == 0;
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

  public JournalEntry getEntry() {
    return entry;
  }

  public int getLineNo() {
    return lineNo;
  }

  public UUID getAccountId() {
    return accountId;
  }

  public Direction getDirection() {
    return direction;
  }

  public BigDecimal getAmount() {
    return amount;
  }
}
