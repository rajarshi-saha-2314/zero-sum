package com.zerosum.payment.service;

import com.zerosum.common.exception.ErrorCode;
import com.zerosum.common.ledger.JournalEntryRequest;
import com.zerosum.payment.client.AccountClient;
import com.zerosum.payment.client.AccountClient.OperationRequest;
import com.zerosum.payment.domain.Transfer;
import com.zerosum.payment.repository.TransferRepository;
import com.zerosum.web.client.LedgerClient;
import com.zerosum.web.client.RemoteCallException;
import java.time.Duration;
import java.util.UUID;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Runs a transfer's steps synchronously over REST (Phases 2-3): debit, credit, ledger entry. Phase
 * 4 replaces this with the Kafka-driven Saga orchestrator; the decision rules below stay the same:
 *
 * <ul>
 *   <li>Debit <b>rejected</b> (e.g. insufficient funds): nothing moved, transfer FAILED.
 *   <li>Debit outcome <b>unknown</b> after retries: reverse it anyway. If it did apply, the money
 *       comes back; if not, the reversal leaves a tombstone so a late debit can never apply.
 *   <li>Credit <b>rejected</b> (e.g. destination frozen): compensate by reversing the debit.
 *   <li>Credit outcome <b>unknown</b>: do NOT reverse (the credit may have landed, and reversing
 *       would create money). Leave the transfer DEBITED for recovery; Phase 4 retries via Kafka.
 * </ul>
 *
 * Each state change is its own short transaction, so no database transaction is held open while
 * waiting on the network.
 */
@Component
public class TransferProcessor {

  private static final Logger log = LoggerFactory.getLogger(TransferProcessor.class);
  static final String MDC_TRANSFER_ID = "transferId";

  private enum Outcome {
    APPLIED,
    REJECTED,
    UNKNOWN
  }

  private record StepResult(Outcome outcome, ErrorCode code) {}

  private final AccountClient accounts;
  private final LedgerClient ledger;
  private final TransferRepository transfers;
  private final TransactionTemplate tx;
  private final TransferProperties.StepRetry retry;

  public TransferProcessor(
      AccountClient accounts,
      LedgerClient ledger,
      TransferRepository transfers,
      TransactionTemplate tx,
      TransferProperties properties) {
    this.accounts = accounts;
    this.ledger = ledger;
    this.transfers = transfers;
    this.tx = tx;
    this.retry = properties.stepRetry();
  }

  public void process(UUID transferId) {
    try (MDC.MDCCloseable ignored = MDC.putCloseable(MDC_TRANSFER_ID, transferId.toString())) {
      Transfer transfer = transfers.findById(transferId).orElseThrow();

      StepResult debit =
          runStep("debit", () -> accounts.debit(transfer.getSourceAccountId(), debitOf(transfer)));
      switch (debit.outcome()) {
        case REJECTED -> {
          update(transferId, t -> t.fail(debit.code()));
          log.info("Transfer failed at debit: {}", debit.code());
          return;
        }
        case UNKNOWN -> {
          compensate(transfer, ErrorCode.DOWNSTREAM_UNAVAILABLE);
          return;
        }
        case APPLIED -> update(transferId, Transfer::markDebited);
      }

      StepResult credit =
          runStep(
              "credit",
              () -> accounts.credit(transfer.getDestinationAccountId(), creditOf(transfer)));
      switch (credit.outcome()) {
        case REJECTED -> compensate(transfer, credit.code());
        case UNKNOWN ->
            log.error("Credit outcome unknown after retries; transfer left DEBITED for recovery");
        case APPLIED -> {
          update(transferId, Transfer::markCredited);
          record(transfer);
        }
      }
    }
  }

  /**
   * Money has fully moved; the transfer is COMPLETED only once the ledger has the entry. If the
   * ledger can't be reached it stays CREDITED: retrying later is safe (the entry's reference is the
   * transfer id) and nothing must be reversed, since both balances are already right.
   */
  private void record(Transfer transfer) {
    StepResult recorded =
        runStep(
            "ledger",
            () ->
                ledger.record(
                    JournalEntryRequest.transfer(
                        transfer.getId(),
                        transfer.getSourceAccountId(),
                        transfer.getDestinationAccountId(),
                        transfer.getAmount(),
                        transfer.getFee())));
    if (recorded.outcome() == Outcome.APPLIED) {
      update(transfer.getId(), Transfer::markCompleted);
      log.info("Transfer completed");
    } else {
      log.error("Ledger entry not recorded ({}); transfer left CREDITED for recovery", recorded);
    }
  }

  private void compensate(Transfer transfer, ErrorCode reason) {
    update(transfer.getId(), t -> t.startCompensation(reason));
    StepResult reversal =
        runStep(
            "reverse-debit",
            () -> accounts.reverseDebit(transfer.getSourceAccountId(), reversalOf(transfer)));
    if (reversal.outcome() == Outcome.APPLIED) {
      update(transfer.getId(), Transfer::markCompensated);
      log.info("Transfer compensated after {}", reason);
    } else {
      log.error("Compensation did not complete ({}); transfer left COMPENSATING", reversal);
    }
  }

  /** Calls a step, retrying only while the outcome is unknown (each step is idempotent). */
  private StepResult runStep(String step, Runnable call) {
    for (int attempt = 1; ; attempt++) {
      try {
        call.run();
        return new StepResult(Outcome.APPLIED, null);
      } catch (RemoteCallException e) {
        if (e.isRejected()) {
          return new StepResult(Outcome.REJECTED, e.errorCode());
        }
        if (attempt >= retry.maxAttempts()) {
          log.warn("{} outcome still unknown after {} attempts: {}", step, attempt, e.getMessage());
          return new StepResult(Outcome.UNKNOWN, e.errorCode());
        }
        log.warn("{} attempt {} outcome unknown ({}); retrying", step, attempt, e.getMessage());
        sleep(retry.backoff().multipliedBy(attempt));
      }
    }
  }

  private void update(UUID transferId, Consumer<Transfer> change) {
    tx.executeWithoutResult(status -> change.accept(transfers.findById(transferId).orElseThrow()));
  }

  private static OperationRequest debitOf(Transfer t) {
    return new OperationRequest(
        t.operationId("DEBIT"),
        t.getId(),
        t.getAmount().amount(),
        t.getFee().amount(),
        t.getInitiatedBy());
  }

  private static OperationRequest creditOf(Transfer t) {
    return new OperationRequest(
        t.operationId("CREDIT"), t.getId(), t.getAmount().amount(), null, null);
  }

  private static OperationRequest reversalOf(Transfer t) {
    return new OperationRequest(
        t.operationId("REVERSE_DEBIT"),
        t.getId(),
        t.getAmount().amount(),
        t.getFee().amount(),
        null);
  }

  private static void sleep(Duration duration) {
    try {
      Thread.sleep(duration);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
