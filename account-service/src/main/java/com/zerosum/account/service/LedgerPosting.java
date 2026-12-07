package com.zerosum.account.service;

import com.zerosum.common.ledger.JournalEntryRequest;
import com.zerosum.web.client.LedgerClient;
import com.zerosum.web.client.RemoteCallException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Sends deposit/withdrawal entries to the ledger. Best effort in Phase 3: the balance change has
 * already committed, so a ledger failure is logged (and shows up in reconciliation) rather than
 * failing the request. Phase 4 replaces this with the Transactional Outbox, which guarantees
 * delivery.
 */
@Component
public class LedgerPosting {

  private static final Logger log = LoggerFactory.getLogger(LedgerPosting.class);

  private final LedgerClient ledger;

  public LedgerPosting(LedgerClient ledger) {
    this.ledger = ledger;
  }

  public void post(JournalEntryRequest entry) {
    try {
      ledger.record(entry);
    } catch (RemoteCallException e) {
      log.error(
          "Ledger entry {} not recorded ({}); reconciliation will report it until it is re-sent",
          entry.reference(),
          e.getMessage());
    }
  }
}
