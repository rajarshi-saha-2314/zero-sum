package com.zerosum.ledger.service;

import com.zerosum.ledger.client.AccountClient;
import com.zerosum.ledger.controller.dto.LedgerDtos.ReportResponse;
import com.zerosum.ledger.domain.BalanceComparison;
import com.zerosum.ledger.domain.BalanceComparison.AccountSnapshot;
import com.zerosum.ledger.domain.ReconciliationReport;
import com.zerosum.ledger.repository.EntryLineRepository;
import com.zerosum.ledger.repository.ReconciliationReportRepository;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Checks that the ledger and account-service agree: for every account, credits - debits in the
 * journal must equal the balance account-service holds. Any difference means money moved without an
 * entry (or the reverse) and is stored in a report for investigation.
 */
@Service
public class ReconciliationService {

  private static final Logger log = LoggerFactory.getLogger(ReconciliationService.class);

  private final AccountClient accounts;
  private final EntryLineRepository lines;
  private final ReconciliationReportRepository reports;
  private final ReconciliationProperties properties;
  private final TransactionTemplate tx;

  public ReconciliationService(
      AccountClient accounts,
      EntryLineRepository lines,
      ReconciliationReportRepository reports,
      ReconciliationProperties properties,
      TransactionTemplate tx) {
    this.accounts = accounts;
    this.lines = lines;
    this.reports = reports;
    this.properties = properties;
    this.tx = tx;
  }

  public ReportResponse run(String triggeredBy) {
    ReconciliationReport report =
        tx.execute(status -> reports.save(new ReconciliationReport(triggeredBy)));
    UUID reportId = report.getId();
    try {
      BalanceComparison result = compare();
      if (!result.mismatches().isEmpty() && properties.recheckDelay().isPositive()) {
        sleep(properties.recheckDelay());
        result = compare().confirmedBy(result);
      }
      BalanceComparison done = result;
      ReportResponse response =
          tx.execute(
              status -> {
                ReconciliationReport stored = reports.findById(reportId).orElseThrow();
                stored.complete(done.accountsChecked(), done.ledgerTotal(), done.mismatches());
                return ReportResponse.from(stored);
              });
      if (done.mismatches().isEmpty() && done.ledgerTotal().signum() == 0) {
        log.info("Reconciliation {}: {} accounts, no mismatches", reportId, done.accountsChecked());
      } else {
        log.warn(
            "Reconciliation {}: {} mismatches, ledger total {}",
            reportId,
            done.mismatches().size(),
            done.ledgerTotal());
      }
      return response;
    } catch (RuntimeException e) {
      tx.executeWithoutResult(status -> reports.findById(reportId).orElseThrow().fail());
      log.error("Reconciliation {} failed: {}", reportId, e.getMessage());
      throw e;
    }
  }

  @Transactional(readOnly = true)
  public List<ReportResponse> latest() {
    return reports.findLatest(PageRequest.of(0, properties.reportsShown())).stream()
        .map(ReportResponse::from)
        .toList();
  }

  private BalanceComparison compare() {
    // Ledger first, then accounts: a transfer finishing in between shows up as a mismatch in this
    // pass, which the re-check then clears.
    Map<UUID, BigDecimal> ledger = new HashMap<>();
    tx.executeWithoutResult(
        status ->
            lines.balancesByAccount().forEach(b -> ledger.put(b.getAccountId(), b.getBalance())));
    List<AccountSnapshot> snapshot =
        accounts.allBalances().stream()
            .map(a -> new AccountSnapshot(a.id(), a.accountNumber(), a.balance()))
            .toList();
    return BalanceComparison.of(ledger, snapshot);
  }

  private static void sleep(Duration duration) {
    try {
      Thread.sleep(duration);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Reconciliation interrupted", e);
    }
  }
}
