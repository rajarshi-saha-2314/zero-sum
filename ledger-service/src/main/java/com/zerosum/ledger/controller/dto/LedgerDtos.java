package com.zerosum.ledger.controller.dto;

import com.zerosum.common.ledger.Direction;
import com.zerosum.common.ledger.EntryType;
import com.zerosum.ledger.domain.EntryLine;
import com.zerosum.ledger.domain.JournalEntry;
import com.zerosum.ledger.domain.ReconciliationMismatch;
import com.zerosum.ledger.domain.ReconciliationReport;
import com.zerosum.ledger.domain.ReconciliationStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Response bodies for the ledger's public endpoints. */
public final class LedgerDtos {

  private LedgerDtos() {}

  /** One line of an account's history, with the entry it belongs to. */
  public record LedgerLineResponse(
      UUID entryId,
      String reference,
      EntryType type,
      String description,
      Direction direction,
      BigDecimal amount,
      String currency,
      Instant createdAt) {

    public static LedgerLineResponse from(EntryLine line) {
      JournalEntry entry = line.getEntry();
      return new LedgerLineResponse(
          entry.getId(),
          entry.getReference(),
          entry.getType(),
          entry.getDescription(),
          line.getDirection(),
          line.getAmount(),
          entry.getCurrency(),
          entry.getCreatedAt());
    }
  }

  public record MismatchResponse(
      UUID accountId,
      String accountNumber,
      BigDecimal ledgerBalance,
      BigDecimal accountBalance,
      BigDecimal difference) {

    static MismatchResponse from(ReconciliationMismatch m) {
      return new MismatchResponse(
          m.getAccountId(),
          m.getAccountNumber(),
          m.getLedgerBalance(),
          m.getAccountBalance(),
          m.getDifference());
    }
  }

  public record ReportResponse(
      UUID id,
      ReconciliationStatus status,
      String triggeredBy,
      Instant startedAt,
      Instant finishedAt,
      Integer accountsChecked,
      Integer mismatchCount,
      BigDecimal ledgerTotal,
      List<MismatchResponse> mismatches) {

    public static ReportResponse from(ReconciliationReport r) {
      return new ReportResponse(
          r.getId(),
          r.getStatus(),
          r.getTriggeredBy(),
          r.getStartedAt(),
          r.getFinishedAt(),
          r.getAccountsChecked(),
          r.getMismatchCount(),
          r.getLedgerTotal(),
          r.getMismatches().stream().map(MismatchResponse::from).toList());
    }
  }
}
