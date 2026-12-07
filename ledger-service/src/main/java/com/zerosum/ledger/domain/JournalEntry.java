package com.zerosum.ledger.domain;

import com.zerosum.common.exception.ErrorCode;
import com.zerosum.common.exception.ZeroSumException;
import com.zerosum.common.ledger.Direction;
import com.zerosum.common.ledger.EntryType;
import com.zerosum.common.ledger.JournalEntryRequest;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Currency;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.domain.Persistable;

/**
 * One balanced business event in the ledger. Immutable: created once via {@link #create} (which
 * enforces zero-sum), never updated; Hibernate is told so with {@code @Immutable}, and the database
 * rejects UPDATE/DELETE as well.
 */
@Entity
@Immutable
@Table(name = "journal_entries")
public class JournalEntry implements Persistable<UUID> {

  private static final int MAX_REFERENCE = 100;

  @Id private UUID id;

  @Column(nullable = false, updatable = false)
  private String reference;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, updatable = false)
  private EntryType type;

  @JdbcTypeCode(SqlTypes.CHAR)
  @Column(nullable = false, length = 3, updatable = false)
  private String currency;

  @Column(updatable = false)
  private String description;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @OneToMany(mappedBy = "entry", cascade = CascadeType.PERSIST)
  @OrderBy("lineNo")
  private List<EntryLine> lines = new ArrayList<>();

  @Transient private boolean isNew = true;

  protected JournalEntry() {}

  /** Validates the request and builds the entry; rejects anything that doesn't balance. */
  public static JournalEntry create(JournalEntryRequest request) {
    validate(request);
    JournalEntry entry = new JournalEntry();
    entry.id = UUID.randomUUID();
    entry.reference = request.reference().trim();
    entry.type = request.type();
    entry.currency = request.currency();
    entry.description = request.description();
    entry.createdAt = Instant.now();
    int lineNo = 1;
    for (JournalEntryRequest.Line line : request.lines()) {
      entry.lines.add(
          new EntryLine(entry, lineNo++, line.accountId(), line.direction(), line.amount()));
    }
    return entry;
  }

  private static void validate(JournalEntryRequest request) {
    if (request.reference() == null
        || request.reference().isBlank()
        || request.reference().trim().length() > MAX_REFERENCE) {
      throw invalid("reference must be 1-" + MAX_REFERENCE + " characters");
    }
    if (request.type() == null) {
      throw invalid("type is required");
    }
    if (request.currency() == null || !isCurrency(request.currency())) {
      throw invalid("currency must be an ISO 4217 code");
    }
    if (request.lines() == null || request.lines().size() < 2) {
      throw new ZeroSumException(
          ErrorCode.UNBALANCED_ENTRY, "A journal entry needs at least two lines");
    }
    BigDecimal net = BigDecimal.ZERO;
    for (JournalEntryRequest.Line line : request.lines()) {
      if (line == null || line.accountId() == null || line.direction() == null) {
        throw invalid("every line needs an accountId and a direction");
      }
      BigDecimal amount = line.amount();
      if (amount == null || amount.signum() <= 0 || amount.stripTrailingZeros().scale() > 2) {
        throw invalid("line amounts must be positive with at most 2 decimals");
      }
      net = line.direction() == Direction.CREDIT ? net.add(amount) : net.subtract(amount);
    }
    if (net.signum() != 0) {
      throw new ZeroSumException(
          ErrorCode.UNBALANCED_ENTRY,
          "Debits and credits differ by " + net.abs().toPlainString() + "; entry rejected");
    }
  }

  /** True if this stored entry is the same event as {@code request} (for idempotent replays). */
  public boolean matches(JournalEntryRequest request) {
    if (type != request.type()
        || !currency.equals(request.currency())
        || lines.size() != request.lines().size()) {
      return false;
    }
    for (int i = 0; i < lines.size(); i++) {
      if (!lines.get(i).matches(request.lines().get(i))) {
        return false;
      }
    }
    return true;
  }

  private static boolean isCurrency(String code) {
    try {
      Currency.getInstance(code);
      return true;
    } catch (IllegalArgumentException e) {
      return false;
    }
  }

  private static ZeroSumException invalid(String message) {
    return new ZeroSumException(ErrorCode.VALIDATION_FAILED, message);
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

  public String getReference() {
    return reference;
  }

  public EntryType getType() {
    return type;
  }

  public String getCurrency() {
    return currency;
  }

  public String getDescription() {
    return description;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public List<EntryLine> getLines() {
    return Collections.unmodifiableList(lines);
  }
}
