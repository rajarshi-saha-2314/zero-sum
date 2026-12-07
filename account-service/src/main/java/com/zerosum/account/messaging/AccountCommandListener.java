package com.zerosum.account.messaging;

import com.zerosum.account.controller.dto.InternalDtos.OperationRequest;
import com.zerosum.account.service.TransferOperationService;
import com.zerosum.common.events.AccountCommand;
import com.zerosum.common.events.AccountEvent;
import com.zerosum.common.events.Topics;
import com.zerosum.common.exception.ErrorCode;
import com.zerosum.common.exception.ZeroSumException;
import com.zerosum.messaging.JsonMessages;
import com.zerosum.messaging.Outbox;
import com.zerosum.messaging.ProcessedMessageRepository;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Saga participant: applies debit/credit/reverse-debit commands and replies with an event.
 *
 * <p>Idempotent twice over: the step itself is keyed by {@code operationId} (a repeat returns the
 * original result), and the reply is written together with the {@code processed_messages} row, so
 * at most one reply per command is ever committed. A business rejection (e.g. insufficient funds)
 * is a normal FAILED reply; anything else is thrown so Kafka redelivers the command.
 */
@Component
public class AccountCommandListener {

  private static final Logger log = LoggerFactory.getLogger(AccountCommandListener.class);
  private static final Set<ErrorCode> RETRYABLE =
      Set.of(
          ErrorCode.CONCURRENT_MODIFICATION,
          ErrorCode.INTERNAL_ERROR,
          ErrorCode.DOWNSTREAM_UNAVAILABLE);

  private final TransferOperationService operations;
  private final ProcessedMessageRepository processed;
  private final Outbox outbox;
  private final JsonMessages json;
  private final TransactionTemplate tx;

  public AccountCommandListener(
      TransferOperationService operations,
      ProcessedMessageRepository processed,
      Outbox outbox,
      JsonMessages json,
      TransactionTemplate tx) {
    this.operations = operations;
    this.processed = processed;
    this.outbox = outbox;
    this.json = json;
    this.tx = tx;
  }

  @KafkaListener(topics = Topics.ACCOUNT_COMMANDS)
  public void onMessage(String payload) {
    handle(json.read(payload, AccountCommand.class));
  }

  public void handle(AccountCommand command) {
    try (MDC.MDCCloseable ignored =
        MDC.putCloseable("transferId", String.valueOf(command.transferId()))) {
      if (processed.existsById(command.messageId())) {
        log.info("Duplicate {} command {} ignored", command.type(), command.messageId());
        return;
      }
      AccountEvent reply = apply(command);
      tx.executeWithoutResult(
          status -> {
            if (processed.markProcessed(command.messageId()) == 1) {
              outbox.add(Topics.ACCOUNT_EVENTS, command.transferId(), reply);
            }
          });
    }
  }

  private AccountEvent apply(AccountCommand command) {
    OperationRequest request =
        new OperationRequest(
            command.operationId(),
            command.transferId(),
            command.amount(),
            command.fee(),
            command.requestedBy());
    try {
      switch (command.type()) {
        case DEBIT -> operations.debit(command.accountId(), request);
        case CREDIT -> operations.credit(command.accountId(), request);
        case REVERSE_DEBIT -> operations.reverseDebit(command.accountId(), request);
      }
      return reply(command, success(command.type()), null);
    } catch (ZeroSumException e) {
      if (RETRYABLE.contains(e.errorCode())) {
        throw e;
      }
      log.info("{} rejected: {}", command.type(), e.errorCode());
      return reply(command, failure(command.type()), e.errorCode().name());
    }
  }

  private static AccountEvent reply(
      AccountCommand command, AccountEvent.Type type, String errorCode) {
    return new AccountEvent(
        AccountEvent.replyIdFor(command.messageId()),
        type,
        command.transferId(),
        command.accountId(),
        errorCode);
  }

  private static AccountEvent.Type success(AccountCommand.Type type) {
    return switch (type) {
      case DEBIT -> AccountEvent.Type.DEBITED;
      case CREDIT -> AccountEvent.Type.CREDITED;
      case REVERSE_DEBIT -> AccountEvent.Type.DEBIT_REVERSED;
    };
  }

  private static AccountEvent.Type failure(AccountCommand.Type type) {
    return switch (type) {
      case DEBIT -> AccountEvent.Type.DEBIT_FAILED;
      case CREDIT -> AccountEvent.Type.CREDIT_FAILED;
      case REVERSE_DEBIT -> AccountEvent.Type.REVERSE_FAILED;
    };
  }
}
