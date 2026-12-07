package com.zerosum.ledger.scheduler;

import com.zerosum.ledger.service.ReconciliationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Nightly run (02:00 in zerosum.reconciliation.zone by default), when traffic is lowest. */
@Component
public class DailyReconciliationJob {

  private static final Logger log = LoggerFactory.getLogger(DailyReconciliationJob.class);

  private final ReconciliationService reconciliation;

  public DailyReconciliationJob(ReconciliationService reconciliation) {
    this.reconciliation = reconciliation;
  }

  @Scheduled(cron = "${zerosum.reconciliation.cron}", zone = "${zerosum.reconciliation.zone}")
  public void run() {
    try {
      reconciliation.run("scheduler");
    } catch (RuntimeException e) {
      // Already recorded as a FAILED report; keep the scheduler thread alive for tomorrow.
      log.error("Scheduled reconciliation failed", e);
    }
  }
}
