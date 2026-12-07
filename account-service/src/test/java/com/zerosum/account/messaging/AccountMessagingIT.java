package com.zerosum.account.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import com.zerosum.account.controller.dto.AccountDtos.AccountResponse;
import com.zerosum.account.support.IntegrationTest;
import com.zerosum.common.events.AccountCommand;
import com.zerosum.common.events.AccountEvent;
import com.zerosum.common.events.RecordJournalEntry;
import com.zerosum.common.events.Topics;
import com.zerosum.common.ledger.JournalEntryRequest;
import com.zerosum.common.money.Money;
import com.zerosum.messaging.JsonMessages;
import com.zerosum.messaging.OutboxRepository;
import com.zerosum.web.security.CurrentUser;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class AccountMessagingIT extends IntegrationTest {

  @Autowired private AccountCommandListener listener;
  @Autowired private OutboxRepository outbox;
  @Autowired private JsonMessages json;

  private List<AccountEvent> repliesFor(UUID transferId) {
    return outbox.findByTopicOrderByCreatedAt(Topics.ACCOUNT_EVENTS).stream()
        .filter(e -> e.getMessageKey().equals(transferId.toString()))
        .map(e -> json.read(e.getPayload(), AccountEvent.class))
        .toList();
  }

  private static AccountCommand command(
      AccountCommand.Type type,
      UUID transferId,
      UUID accountId,
      String amount,
      String fee,
      UUID requestedBy) {
    UUID operationId =
        UUID.nameUUIDFromBytes((transferId + ":" + type).getBytes(StandardCharsets.UTF_8));
    return new AccountCommand(
        UUID.randomUUID(),
        type,
        transferId,
        accountId,
        operationId,
        new BigDecimal(amount),
        fee == null ? null : new BigDecimal(fee),
        requestedBy);
  }

  @Test
  void depositWritesItsLedgerCommandToTheOutbox() {
    CurrentUser owner = newCustomer();
    AccountResponse account = openAccount(owner, null);
    UUID key = UUID.randomUUID();

    balanceService.deposit(owner, account.id(), Money.inr("300.00"), key);

    assertThat(outbox.findByTopicOrderByCreatedAt(Topics.LEDGER_COMMANDS))
        .map(e -> json.read(e.getPayload(), RecordJournalEntry.class).entry())
        .contains(JournalEntryRequest.deposit(key, account.id(), Money.inr("300.00")));
  }

  @Test
  void duplicateCommandIsAppliedAndAnsweredOnce() {
    CurrentUser owner = newCustomer();
    AccountResponse account = openAccount(owner, "100.00");
    UUID transferId = UUID.randomUUID();
    AccountCommand debit =
        command(AccountCommand.Type.DEBIT, transferId, account.id(), "40.00", "1.00", owner.id());

    listener.handle(debit);
    listener.handle(debit); // Kafka redelivery

    assertThat(balanceOf(account.id())).isEqualTo(Money.inr("59.00"));
    assertThat(repliesFor(transferId))
        .singleElement()
        .satisfies(
            e -> {
              assertThat(e.type()).isEqualTo(AccountEvent.Type.DEBITED);
              assertThat(e.messageId()).isEqualTo(AccountEvent.replyIdFor(debit.messageId()));
            });
  }

  @Test
  void businessRejectionBecomesAFailedReply() {
    CurrentUser owner = newCustomer();
    AccountResponse account = openAccount(owner, "10.00");
    UUID transferId = UUID.randomUUID();

    listener.handle(
        command(AccountCommand.Type.DEBIT, transferId, account.id(), "50.00", "0.00", owner.id()));

    assertThat(repliesFor(transferId))
        .singleElement()
        .satisfies(
            e -> {
              assertThat(e.type()).isEqualTo(AccountEvent.Type.DEBIT_FAILED);
              assertThat(e.errorCode()).isEqualTo("INSUFFICIENT_FUNDS");
            });
    assertThat(balanceOf(account.id())).isEqualTo(Money.inr("10.00"));
  }

  @Test
  void reversalBeforeALateDebitBlocksTheDebit() {
    CurrentUser owner = newCustomer();
    AccountResponse account = openAccount(owner, "100.00");
    UUID transferId = UUID.randomUUID();

    listener.handle(
        command(
            AccountCommand.Type.REVERSE_DEBIT, transferId, account.id(), "40.00", "0.00", null));
    listener.handle(
        command(AccountCommand.Type.DEBIT, transferId, account.id(), "40.00", "0.00", owner.id()));

    assertThat(repliesFor(transferId))
        .extracting(AccountEvent::type)
        .containsExactly(AccountEvent.Type.DEBIT_REVERSED, AccountEvent.Type.DEBIT_FAILED);
    assertThat(balanceOf(account.id())).isEqualTo(Money.inr("100.00"));
  }
}
