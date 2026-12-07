package com.zerosum.payment.saga;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zerosum.common.events.AccountCommand;
import com.zerosum.common.events.AccountEvent;
import com.zerosum.common.events.TransferEvent;
import com.zerosum.common.exception.ErrorCode;
import com.zerosum.common.exception.ZeroSumException;
import com.zerosum.common.ledger.JournalEntryRequest;
import com.zerosum.common.money.Money;
import com.zerosum.payment.controller.dto.TransferDtos.CreateTransferRequest;
import com.zerosum.payment.controller.dto.TransferDtos.TransferResponse;
import com.zerosum.payment.domain.Transfer;
import com.zerosum.payment.domain.TransferStatus;
import com.zerosum.payment.domain.TransferType;
import com.zerosum.payment.support.FakeAccountClient.FakeAccount;
import com.zerosum.payment.support.IntegrationTest;
import com.zerosum.web.security.CurrentUser;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TransferSagaIT extends IntegrationTest {

  private CurrentUser alice;
  private FakeAccount aliceAccount;
  private FakeAccount bobAccount;

  @BeforeEach
  void setUp() {
    alice = newCustomer();
    aliceAccount = openAccount(alice);
    bobAccount = openAccount(newCustomer());
  }

  private TransferResponse transfer(String amount) {
    return send(alice, request(aliceAccount, bobAccount, amount, TransferType.DOMESTIC)).transfer();
  }

  @Test
  void createSavesPendingTransferAndQueuesTheDebit() {
    TransferResponse response = transfer("1000.00");
    Transfer transfer = transferRepository.findById(response.id()).orElseThrow();

    assertThat(response.status()).isEqualTo(TransferStatus.PENDING);
    assertThat(response.fee()).isEqualByComparingTo("2.00");
    assertThat(commandsFor(response.id()))
        .singleElement()
        .satisfies(
            c -> {
              assertThat(c.type()).isEqualTo(AccountCommand.Type.DEBIT);
              assertThat(c.accountId()).isEqualTo(aliceAccount.id);
              assertThat(c.amount()).isEqualByComparingTo("1000.00");
              assertThat(c.fee()).isEqualByComparingTo("2.00");
              assertThat(c.operationId()).isEqualTo(transfer.operationId("DEBIT"));
            });
  }

  @Test
  void happyPathCompletesAndRecordsTheJournalEntry() {
    UUID id = transfer("1000.00").id();

    reply(id, AccountEvent.Type.DEBITED, null);
    assertThat(statusOf(id)).isEqualTo(TransferStatus.DEBITED);
    assertThat(commandsFor(id))
        .extracting(AccountCommand::type, AccountCommand::accountId)
        .containsExactly(
            org.assertj.core.groups.Tuple.tuple(AccountCommand.Type.DEBIT, aliceAccount.id),
            org.assertj.core.groups.Tuple.tuple(AccountCommand.Type.CREDIT, bobAccount.id));

    reply(id, AccountEvent.Type.CREDITED, null);
    assertThat(statusOf(id)).isEqualTo(TransferStatus.COMPLETED);
    assertThat(ledgerCommandsFor(id))
        .singleElement()
        .satisfies(
            c ->
                assertThat(c.entry())
                    .isEqualTo(
                        JournalEntryRequest.transfer(
                            id,
                            aliceAccount.id,
                            bobAccount.id,
                            Money.inr("1000.00"),
                            Money.inr("2.00"))));
    assertThat(transferEventsFor(id))
        .extracting(TransferEvent::type)
        .containsExactly(TransferEvent.Type.TRANSFER_COMPLETED);
  }

  @Test
  void rejectedDebitFailsWithoutFurtherSteps() {
    UUID id = transfer("9999.00").id();

    reply(id, AccountEvent.Type.DEBIT_FAILED, "INSUFFICIENT_FUNDS");

    Transfer transfer = transferRepository.findById(id).orElseThrow();
    assertThat(transfer.getStatus()).isEqualTo(TransferStatus.FAILED);
    assertThat(transfer.getFailureCode()).isEqualTo("INSUFFICIENT_FUNDS");
    assertThat(commandsFor(id)).hasSize(1); // only the debit
    assertThat(ledgerCommandsFor(id)).isEmpty();
    assertThat(transferEventsFor(id))
        .extracting(TransferEvent::type)
        .containsExactly(TransferEvent.Type.TRANSFER_FAILED);
  }

  @Test
  void failedCreditIsCompensatedByReversingTheDebit() {
    UUID id = transfer("1000.00").id();
    reply(id, AccountEvent.Type.DEBITED, null);

    reply(id, AccountEvent.Type.CREDIT_FAILED, "ACCOUNT_NOT_ACTIVE");
    assertThat(statusOf(id)).isEqualTo(TransferStatus.COMPENSATING);
    AccountCommand reversal = commandsFor(id).get(2);
    assertThat(reversal.type()).isEqualTo(AccountCommand.Type.REVERSE_DEBIT);
    assertThat(reversal.accountId()).isEqualTo(aliceAccount.id);
    assertThat(reversal.fee()).isEqualByComparingTo("2.00"); // the fee is refunded too

    reply(id, AccountEvent.Type.DEBIT_REVERSED, null);
    Transfer transfer = transferRepository.findById(id).orElseThrow();
    assertThat(transfer.getStatus()).isEqualTo(TransferStatus.FAILED);
    assertThat(transfer.getFailureCode()).isEqualTo("ACCOUNT_NOT_ACTIVE");
    assertThat(ledgerCommandsFor(id)).isEmpty(); // no completed entry in the ledger
  }

  @Test
  void duplicateEventIsProcessedOnce() {
    UUID id = transfer("1000.00").id();
    AccountEvent debited = reply(id, AccountEvent.Type.DEBITED, null);

    saga.handle(debited); // Kafka redelivers the same message

    assertThat(commandsFor(id)).hasSize(2); // DEBIT + one CREDIT, not two
    assertThat(statusOf(id)).isEqualTo(TransferStatus.DEBITED);
  }

  @Test
  void eventThatDoesNotFitTheStateIsIgnored() {
    UUID id = transfer("1000.00").id();

    reply(id, AccountEvent.Type.CREDITED, null); // can't be credited before it's debited

    assertThat(statusOf(id)).isEqualTo(TransferStatus.PENDING);
    assertThat(ledgerCommandsFor(id)).isEmpty();
  }

  @Test
  void feesDependOnTypeAndTier() {
    TransferResponse international =
        send(alice, request(aliceAccount, bobAccount, "1000.00", TransferType.INTERNATIONAL))
            .transfer();
    assertThat(international.fee()).isEqualByComparingTo("60.00");

    FakeAccount premium = accounts.open(alice.id(), "PREMIUM");
    TransferResponse free =
        send(alice, request(premium, bobAccount, "1000.00", TransferType.DOMESTIC)).transfer();
    assertThat(free.fee()).isEqualByComparingTo("0.00");
  }

  @Test
  void invalidRequestsAreRefusedBeforeAnythingIsQueued() {
    FakeAccount frozen = openAccount(alice);
    frozen.status = "FROZEN";

    assertRefused(
        alice,
        request(aliceAccount, aliceAccount, "10.00", TransferType.DOMESTIC),
        ErrorCode.VALIDATION_FAILED);
    assertRefused(
        alice,
        request(aliceAccount, bobAccount, "200000.01", TransferType.DOMESTIC),
        ErrorCode.LIMIT_EXCEEDED);
    assertRefused(
        alice,
        new CreateTransferRequest(
            aliceAccount.id, "FEES-0000", new BigDecimal("10.00"), TransferType.DOMESTIC),
        ErrorCode.ACCOUNT_NOT_FOUND);
    assertRefused(
        alice,
        new CreateTransferRequest(
            aliceAccount.id, "ZS9999999999", new BigDecimal("10.00"), TransferType.DOMESTIC),
        ErrorCode.ACCOUNT_NOT_FOUND);
    assertRefused(
        newCustomer(),
        request(aliceAccount, bobAccount, "10.00", TransferType.DOMESTIC),
        ErrorCode.ACCOUNT_NOT_FOUND);
    assertRefused(
        alice,
        request(frozen, bobAccount, "10.00", TransferType.DOMESTIC),
        ErrorCode.ACCOUNT_NOT_ACTIVE);
  }

  private void assertRefused(CurrentUser user, CreateTransferRequest request, ErrorCode code) {
    assertThatThrownBy(() -> send(user, request))
        .isInstanceOfSatisfying(
            ZeroSumException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
  }
}
