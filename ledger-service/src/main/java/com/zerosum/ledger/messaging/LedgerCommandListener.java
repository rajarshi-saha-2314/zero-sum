package com.zerosum.ledger.messaging;

import com.zerosum.common.events.RecordJournalEntry;
import com.zerosum.common.events.Topics;
import com.zerosum.common.exception.ZeroSumException;
import com.zerosum.ledger.service.LedgerService;
import com.zerosum.messaging.JsonMessages;
import com.zerosum.messaging.ProcessedMessageRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Records journal entries sent by account-service (deposits, withdrawals) and payment-service
 * (transfers). Duplicates are dropped by message id, and recording is idempotent by the entry's
 * reference anyway, so a crash between the two steps is harmless.
 */
@Component
public class LedgerCommandListener {

  private static final Logger log = LoggerFactory.getLogger(LedgerCommandListener.class);

  private final LedgerService ledger;
  private final ProcessedMessageRepository processed;
  private final JsonMessages json;
  private final TransactionTemplate tx;

  public LedgerCommandListener(
      LedgerService ledger,
      ProcessedMessageRepository processed,
      JsonMessages json,
      TransactionTemplate tx) {
    this.ledger = ledger;
    this.processed = processed;
    this.json = json;
    this.tx = tx;
  }

  @KafkaListener(topics = Topics.LEDGER_COMMANDS)
  public void onMessage(String payload) {
    handle(json.read(payload, RecordJournalEntry.class));
  }

  public void handle(RecordJournalEntry command) {
    if (processed.existsById(command.messageId())) {
      log.info("Duplicate ledger command {} ignored", command.messageId());
      return;
    }
    try {
      ledger.record(command.entry());
    } catch (ZeroSumException e) {
      // An unbalanced or conflicting entry is a bug in the sender; retrying can't fix it, and
      // reconciliation will show the gap. Log loudly and move on.
      log.error("Rejected ledger entry {}: {}", command.entry().reference(), e.getMessage());
    }
    tx.executeWithoutResult(status -> processed.markProcessed(command.messageId()));
  }
}
