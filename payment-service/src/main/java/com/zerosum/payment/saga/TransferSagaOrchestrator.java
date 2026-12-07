package com.zerosum.payment.saga;

import com.zerosum.common.events.AccountCommand;
import com.zerosum.common.events.AccountEvent;
import com.zerosum.common.events.RecordJournalEntry;
import com.zerosum.common.events.Topics;
import com.zerosum.common.events.TransferEvent;
import com.zerosum.common.exception.ErrorCode;
import com.zerosum.common.ledger.JournalEntryRequest;
import com.zerosum.messaging.JsonMessages;
import com.zerosum.messaging.Outbox;
import com.zerosum.messaging.ProcessedMessageRepository;
import com.zerosum.payment.domain.Transfer;
import com.zerosum.payment.domain.TransferStatus;
import com.zerosum.payment.repository.TransferRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Orchestrated Saga for a transfer:
 *
 * <pre>
 *   PENDING --DebitCommand--> account-service
 *     DEBITED       -> CreditCommand
 *     DEBIT_FAILED  -> FAILED                                   (nothing moved)
 *   DEBITED
 *     CREDITED      -> COMPLETED + RecordJournalEntry + TransferCompleted
 *     CREDIT_FAILED -> COMPENSATING + ReverseDebitCommand
 *   COMPENSATING
 *     DEBIT_REVERSED -> FAILED + TransferFailed                 (money back, fee included)
 * </pre>
 *
 * Every reaction runs in ONE transaction: mark the event processed, change the transfer, and put
 * the next command in the outbox. A redelivered event finds its id in processed_messages and does
 * nothing; an event that doesn't fit the transfer's current state is ignored.
 */
@Component
public class TransferSagaOrchestrator {

  private static final Logger log = LoggerFactory.getLogger(TransferSagaOrchestrator.class);

  private final TransferRepository transfers;
  private final ProcessedMessageRepository processed;
  private final Outbox outbox;
  private final JsonMessages json;
  private final TransactionTemplate tx;
  private final io.micrometer.core.instrument.MeterRegistry metrics;

  public TransferSagaOrchestrator(
      TransferRepository transfers,
      ProcessedMessageRepository processed,
      Outbox outbox,
      JsonMessages json,
      TransactionTemplate tx,
      io.micrometer.core.instrument.MeterRegistry metrics) {
    this.transfers = transfers;
    this.processed = processed;
    this.outbox = outbox;
    this.json = json;
    this.tx = tx;
    this.metrics = metrics;
  }

  /** Step 1, inside the transaction that saves the PENDING transfer. */
  @Transactional(propagation = Propagation.MANDATORY)
  public void start(Transfer transfer) {
    send(transfer, AccountCommand.Type.DEBIT);
  }

  @KafkaListener(topics = Topics.ACCOUNT_EVENTS)
  public void onMessage(String payload) {
    handle(json.read(payload, AccountEvent.class));
  }

  public void handle(AccountEvent event) {
    try (MDC.MDCCloseable ignored =
        MDC.putCloseable("transferId", String.valueOf(event.transferId()))) {
      tx.executeWithoutResult(status -> react(event));
    }
  }

  private void react(AccountEvent event) {
    if (processed.markProcessed(event.messageId()) == 0) {
      log.info("Duplicate {} ignored", event.type());
      return;
    }
    Transfer transfer = transfers.findById(event.transferId()).orElse(null);
    if (transfer == null) {
      log.warn("{} for unknown transfer ignored", event.type());
      return;
    }
    TransferStatus status = transfer.getStatus();
    switch (event.type()) {
      case DEBITED -> {
        if (expect(status, TransferStatus.PENDING, event)) {
          transfer.markDebited();
          send(transfer, AccountCommand.Type.CREDIT);
        }
      }
      case DEBIT_FAILED -> {
        if (expect(status, TransferStatus.PENDING, event)) {
          transfer.fail(code(event));
          finished(transfer, TransferEvent.Type.TRANSFER_FAILED);
        }
      }
      case CREDITED -> {
        if (expect(status, TransferStatus.DEBITED, event)) {
          transfer.markCredited();
          transfer.markCompleted();
          outbox.add(
              Topics.LEDGER_COMMANDS,
              transfer.getId(),
              new RecordJournalEntry(
                  UUID.randomUUID(),
                  JournalEntryRequest.transfer(
                      transfer.getId(),
                      transfer.getSourceAccountId(),
                      transfer.getDestinationAccountId(),
                      transfer.getAmount(),
                      transfer.getFee())));
          finished(transfer, TransferEvent.Type.TRANSFER_COMPLETED);
        }
      }
      case CREDIT_FAILED -> {
        if (expect(status, TransferStatus.DEBITED, event)) {
          transfer.startCompensation(code(event));
          send(transfer, AccountCommand.Type.REVERSE_DEBIT); // compensating action
        }
      }
      case DEBIT_REVERSED -> {
        if (expect(status, TransferStatus.COMPENSATING, event)) {
          transfer.markCompensated();
          finished(transfer, TransferEvent.Type.TRANSFER_FAILED);
        }
      }
      case REVERSE_FAILED ->
          log.error(
              "Reversal rejected ({}); transfer left COMPENSATING for manual action",
              event.errorCode());
    }
  }

  private void send(Transfer transfer, AccountCommand.Type type) {
    boolean debitSide = type != AccountCommand.Type.CREDIT;
    BigDecimal fee = debitSide ? transfer.getFee().amount() : null;
    outbox.add(
        Topics.ACCOUNT_COMMANDS,
        transfer.getId(),
        new AccountCommand(
            UUID.randomUUID(),
            type,
            transfer.getId(),
            debitSide ? transfer.getSourceAccountId() : transfer.getDestinationAccountId(),
            transfer.operationId(type.name()),
            transfer.getAmount().amount(),
            fee,
            type == AccountCommand.Type.DEBIT ? transfer.getInitiatedBy() : null));
    log.info("{} command queued", type);
  }

  private void finished(Transfer transfer, TransferEvent.Type type) {
    // Dashboard counter; may over-count by one if this transaction rolls back and is redelivered.
    metrics
        .counter(
            "zerosum.transfers.finished",
            "outcome",
            type == TransferEvent.Type.TRANSFER_COMPLETED ? "completed" : "failed",
            "type",
            transfer.getType().name())
        .increment();
    outbox.add(
        Topics.TRANSFER_EVENTS,
        transfer.getId(),
        new TransferEvent(
            UUID.randomUUID(),
            type,
            transfer.getId(),
            transfer.getInitiatedBy(),
            transfer.getSourceAccountId(),
            transfer.getDestinationAccountId(),
            transfer.getDestinationCustomerId(),
            transfer.getAmount().amount(),
            transfer.getFee().amount(),
            transfer.getAmount().currency().getCurrencyCode(),
            transfer.getFailureCode(),
            Instant.now()));
    log.info("Transfer {}", transfer.getStatus());
  }

  private static boolean expect(TransferStatus actual, TransferStatus expected, AccountEvent e) {
    if (actual != expected) {
      log.warn("{} ignored: transfer is {}, expected {}", e.type(), actual, expected);
      return false;
    }
    return true;
  }

  private static ErrorCode code(AccountEvent event) {
    try {
      return ErrorCode.valueOf(event.errorCode());
    } catch (IllegalArgumentException | NullPointerException e) {
      return ErrorCode.INTERNAL_ERROR;
    }
  }
}
