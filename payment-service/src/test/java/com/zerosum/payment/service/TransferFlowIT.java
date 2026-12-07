package com.zerosum.payment.service;

import static com.zerosum.payment.support.FakeAccountClient.CREDIT;
import static com.zerosum.payment.support.FakeAccountClient.DEBIT;
import static com.zerosum.payment.support.FakeAccountClient.REVERSE_DEBIT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zerosum.common.exception.ErrorCode;
import com.zerosum.common.exception.ZeroSumException;
import com.zerosum.common.ledger.JournalEntryRequest;
import com.zerosum.common.money.Money;
import com.zerosum.payment.client.AccountClient.OperationRequest;
import com.zerosum.payment.controller.dto.TransferDtos.CreateTransferRequest;
import com.zerosum.payment.controller.dto.TransferDtos.TransferResponse;
import com.zerosum.payment.domain.Transfer;
import com.zerosum.payment.domain.TransferStatus;
import com.zerosum.payment.domain.TransferType;
import com.zerosum.payment.support.FakeAccountClient.FakeAccount;
import com.zerosum.payment.support.FakeAccountClient.Fault;
import com.zerosum.payment.support.IntegrationTest;
import com.zerosum.web.client.RemoteCallException;
import com.zerosum.web.security.CurrentUser;
import java.math.BigDecimal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TransferFlowIT extends IntegrationTest {

  private CurrentUser alice;
  private CurrentUser bob;
  private FakeAccount aliceAccount;
  private FakeAccount bobAccount;
  private Money feesBefore;

  @BeforeEach
  void setUp() {
    alice = newCustomer();
    bob = newCustomer();
    aliceAccount = openAccount(alice, "10000.00");
    bobAccount = openAccount(bob, "0.00");
    feesBefore = accounts.balanceOf(accounts.feesAccount());
  }

  private Money feesCollected() {
    return accounts.balanceOf(accounts.feesAccount()).minus(feesBefore);
  }

  private void assertUntouched() {
    assertThat(accounts.balanceOf(aliceAccount)).isEqualTo(Money.inr("10000.00"));
    assertThat(accounts.balanceOf(bobAccount)).isEqualTo(Money.inr("0.00"));
    assertThat(feesCollected()).isEqualTo(Money.inr("0.00"));
  }

  @Test
  void domesticTransferCompletesAndChargesTheFee() {
    TransferResponse transfer =
        send(alice, request(aliceAccount, bobAccount, "1000.00", TransferType.DOMESTIC)).transfer();

    assertThat(transfer.status()).isEqualTo(TransferStatus.COMPLETED);
    assertThat(transfer.fee()).isEqualByComparingTo("2.00");
    assertThat(transfer.totalDebited()).isEqualByComparingTo("1002.00");
    assertThat(accounts.balanceOf(aliceAccount)).isEqualTo(Money.inr("8998.00"));
    assertThat(accounts.balanceOf(bobAccount)).isEqualTo(Money.inr("1000.00"));
    assertThat(feesCollected()).isEqualTo(Money.inr("2.00"));
    assertThat(transferRepository.findById(transfer.id()).orElseThrow().getStatus())
        .isEqualTo(TransferStatus.COMPLETED);
    assertThat(ledger.forTransfer(transfer.id()))
        .containsExactly(
            JournalEntryRequest.transfer(
                transfer.id(),
                aliceAccount.id,
                bobAccount.id,
                Money.inr("1000.00"),
                Money.inr("2.00")));
  }

  @Test
  void ledgerOutageLeavesTheTransferCreditedWithoutReversingIt() {
    ledger.failNext(3);

    TransferResponse transfer =
        send(alice, request(aliceAccount, bobAccount, "1000.00", TransferType.DOMESTIC)).transfer();

    // Both balances are already right; only the ledger entry is missing, so nothing is undone.
    assertThat(transfer.status()).isEqualTo(TransferStatus.CREDITED);
    assertThat(accounts.callsTo(REVERSE_DEBIT)).isZero();
    assertThat(accounts.balanceOf(aliceAccount)).isEqualTo(Money.inr("8998.00"));
    assertThat(accounts.balanceOf(bobAccount)).isEqualTo(Money.inr("1000.00"));
    assertThat(ledger.forTransfer(transfer.id())).isEmpty();
  }

  @Test
  void ledgerBlipIsRetried() {
    ledger.failNext(1);

    TransferResponse transfer =
        send(alice, request(aliceAccount, bobAccount, "1000.00", TransferType.DOMESTIC)).transfer();

    assertThat(transfer.status()).isEqualTo(TransferStatus.COMPLETED);
    assertThat(ledger.forTransfer(transfer.id())).hasSize(1);
  }

  @Test
  void internationalAndPremiumFeesApply() {
    TransferResponse international =
        send(alice, request(aliceAccount, bobAccount, "1000.00", TransferType.INTERNATIONAL))
            .transfer();
    assertThat(international.fee()).isEqualByComparingTo("60.00"); // 1% + 50

    FakeAccount premium = accounts.open(alice.id(), "PREMIUM", "5000.00");
    TransferResponse free =
        send(alice, request(premium, bobAccount, "1000.00", TransferType.DOMESTIC)).transfer();
    assertThat(free.fee()).isEqualByComparingTo("0.00");
    assertThat(free.status()).isEqualTo(TransferStatus.COMPLETED);
  }

  @Test
  void insufficientFundsFailsWithoutMovingMoney() {
    // 9999 + 10 fee > 10000
    TransferResponse transfer =
        send(alice, request(aliceAccount, bobAccount, "9999.00", TransferType.DOMESTIC)).transfer();

    assertThat(transfer.status()).isEqualTo(TransferStatus.FAILED);
    assertThat(transfer.failureCode()).isEqualTo("INSUFFICIENT_FUNDS");
    assertThat(accounts.callsTo(CREDIT)).isZero();
    assertThat(ledger.forTransfer(transfer.id())).isEmpty();
    assertUntouched();
  }

  @Test
  void rejectedCreditIsCompensatedIncludingTheFee() {
    accounts.inject(CREDIT, Fault.REJECT, 1);

    TransferResponse transfer =
        send(alice, request(aliceAccount, bobAccount, "1000.00", TransferType.DOMESTIC)).transfer();

    assertThat(transfer.status()).isEqualTo(TransferStatus.FAILED);
    assertThat(transfer.failureCode()).isEqualTo("ACCOUNT_NOT_ACTIVE");
    assertThat(accounts.callsTo(CREDIT)).isEqualTo(1); // a rejection is final: no retry
    assertThat(accounts.callsTo(REVERSE_DEBIT)).isEqualTo(1);
    assertThat(ledger.forTransfer(transfer.id())).isEmpty(); // no completed entry
    assertUntouched();
  }

  @Test
  void creditResponseLostOnceIsRetriedAndAppliedOnlyOnce() {
    accounts.inject(CREDIT, Fault.LOSE_RESPONSE, 1);

    TransferResponse transfer =
        send(alice, request(aliceAccount, bobAccount, "1000.00", TransferType.DOMESTIC)).transfer();

    assertThat(transfer.status()).isEqualTo(TransferStatus.COMPLETED);
    assertThat(accounts.callsTo(CREDIT)).isEqualTo(2);
    assertThat(accounts.balanceOf(bobAccount)).isEqualTo(Money.inr("1000.00"));
  }

  @Test
  void creditOutcomeUnknownIsNotReversed() {
    accounts.inject(CREDIT, Fault.LOSE_REQUEST, 3);

    TransferResponse transfer =
        send(alice, request(aliceAccount, bobAccount, "1000.00", TransferType.DOMESTIC)).transfer();

    // Reversing here could create money if the credit did land, so it waits for recovery.
    assertThat(transfer.status()).isEqualTo(TransferStatus.DEBITED);
    assertThat(accounts.callsTo(CREDIT)).isEqualTo(3);
    assertThat(accounts.callsTo(REVERSE_DEBIT)).isZero();
    assertThat(accounts.balanceOf(aliceAccount)).isEqualTo(Money.inr("8998.00"));
  }

  @Test
  void debitAppliedButUnconfirmedIsReversed() {
    accounts.inject(DEBIT, Fault.LOSE_RESPONSE, 3);

    TransferResponse transfer =
        send(alice, request(aliceAccount, bobAccount, "1000.00", TransferType.DOMESTIC)).transfer();

    assertThat(transfer.status()).isEqualTo(TransferStatus.FAILED);
    assertThat(transfer.failureCode()).isEqualTo("DOWNSTREAM_UNAVAILABLE");
    assertThat(accounts.callsTo(DEBIT)).isEqualTo(3);
    assertThat(accounts.callsTo(CREDIT)).isZero();
    assertUntouched();
  }

  @Test
  void debitThatNeverArrivedIsTombstonedAgainstALateDelivery() {
    accounts.inject(DEBIT, Fault.LOSE_REQUEST, 3);

    TransferResponse response =
        send(alice, request(aliceAccount, bobAccount, "1000.00", TransferType.DOMESTIC)).transfer();
    assertThat(response.status()).isEqualTo(TransferStatus.FAILED);
    assertUntouched();

    // The "lost" debit finally arrives: it must be refused, not take money for a failed transfer.
    Transfer transfer = transferRepository.findById(response.id()).orElseThrow();
    OperationRequest lateDebit =
        new OperationRequest(
            transfer.operationId("DEBIT"),
            transfer.getId(),
            new BigDecimal("1000.00"),
            new BigDecimal("2.00"),
            alice.id());
    assertThatThrownBy(() -> accounts.debit(aliceAccount.id, lateDebit))
        .isInstanceOfSatisfying(
            RemoteCallException.class,
            e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.OPERATION_ALREADY_REVERSED));
    assertUntouched();
  }

  @Test
  void stuckCompensationIsLeftCompensating() {
    accounts.inject(CREDIT, Fault.REJECT, 1);
    accounts.inject(REVERSE_DEBIT, Fault.LOSE_REQUEST, 3);

    TransferResponse transfer =
        send(alice, request(aliceAccount, bobAccount, "1000.00", TransferType.DOMESTIC)).transfer();

    assertThat(transfer.status()).isEqualTo(TransferStatus.COMPENSATING);
    assertThat(accounts.callsTo(REVERSE_DEBIT)).isEqualTo(3);
  }

  @Test
  void invalidRequestsAreRefusedBeforeAnyMoneyMoves() {
    FakeAccount frozen = openAccount(alice, "500.00");
    frozen.status = "FROZEN";
    CreateTransferRequest toSystem =
        new CreateTransferRequest(
            aliceAccount.id, "FEES-0000", new BigDecimal("10.00"), TransferType.DOMESTIC);
    CreateTransferRequest toUnknown =
        new CreateTransferRequest(
            aliceAccount.id, "ZS9999999999", new BigDecimal("10.00"), TransferType.DOMESTIC);

    assertRefused(
        alice,
        request(aliceAccount, aliceAccount, "10.00", TransferType.DOMESTIC),
        ErrorCode.VALIDATION_FAILED);
    assertRefused(
        alice,
        request(aliceAccount, bobAccount, "200000.01", TransferType.DOMESTIC),
        ErrorCode.LIMIT_EXCEEDED);
    assertRefused(alice, toSystem, ErrorCode.ACCOUNT_NOT_FOUND);
    assertRefused(alice, toUnknown, ErrorCode.ACCOUNT_NOT_FOUND);
    // Bob cannot send from Alice's account; it looks like it doesn't exist.
    assertRefused(
        bob,
        request(aliceAccount, bobAccount, "10.00", TransferType.DOMESTIC),
        ErrorCode.ACCOUNT_NOT_FOUND);
    assertRefused(
        alice,
        request(frozen, bobAccount, "10.00", TransferType.DOMESTIC),
        ErrorCode.ACCOUNT_NOT_ACTIVE);

    assertThat(accounts.callsTo(DEBIT)).isZero();
    assertUntouched();
  }

  private void assertRefused(CurrentUser user, CreateTransferRequest request, ErrorCode code) {
    assertThatThrownBy(() -> send(user, request))
        .isInstanceOfSatisfying(
            ZeroSumException.class, e -> assertThat(e.errorCode()).isEqualTo(code));
  }
}
