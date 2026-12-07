package com.zerosum.payment.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zerosum.common.exception.ErrorCode;
import com.zerosum.common.money.Money;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TransferTest {

  private final UUID sender = UUID.randomUUID();
  private final UUID receiver = UUID.randomUUID();

  private Transfer newTransfer() {
    return new Transfer(
        sender,
        UUID.randomUUID(),
        UUID.randomUUID(),
        receiver,
        Money.inr("1000.00"),
        Money.inr("2.00"),
        TransferType.DOMESTIC);
  }

  @Test
  void happyPathEndsCompleted() {
    Transfer transfer = newTransfer();
    assertThat(transfer.getStatus()).isEqualTo(TransferStatus.PENDING);

    transfer.markDebited();
    transfer.markCredited();
    transfer.markCompleted();

    assertThat(transfer.getStatus()).isEqualTo(TransferStatus.COMPLETED);
    assertThat(transfer.getStatus().isFinal()).isTrue();
    assertThat(transfer.getFailureCode()).isNull();
  }

  @Test
  void rejectedDebitFailsImmediately() {
    Transfer transfer = newTransfer();
    transfer.fail(ErrorCode.INSUFFICIENT_FUNDS);

    assertThat(transfer.getStatus()).isEqualTo(TransferStatus.FAILED);
    assertThat(transfer.getFailureCode()).isEqualTo("INSUFFICIENT_FUNDS");
  }

  @Test
  void compensationKeepsTheOriginalReason() {
    Transfer transfer = newTransfer();
    transfer.markDebited();
    transfer.startCompensation(ErrorCode.ACCOUNT_NOT_ACTIVE);
    assertThat(transfer.getStatus()).isEqualTo(TransferStatus.COMPENSATING);

    transfer.markCompensated();

    assertThat(transfer.getStatus()).isEqualTo(TransferStatus.FAILED);
    assertThat(transfer.getFailureCode()).isEqualTo("ACCOUNT_NOT_ACTIVE");
  }

  @Test
  void illegalMovesAreRefused() {
    Transfer pending = newTransfer();
    assertThatThrownBy(pending::markCompleted).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(pending::markCredited).isInstanceOf(IllegalStateException.class);

    Transfer debited = newTransfer();
    debited.markDebited();
    // Once money left the source, the transfer can only finish or be compensated.
    assertThatThrownBy(() -> debited.fail(ErrorCode.INTERNAL_ERROR))
        .isInstanceOf(IllegalStateException.class);

    Transfer completed = newTransfer();
    completed.markDebited();
    completed.markCredited();
    completed.markCompleted();
    assertThatThrownBy(() -> completed.startCompensation(ErrorCode.INTERNAL_ERROR))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void operationIdsAreStablePerStepAndDistinctAcrossSteps() {
    Transfer transfer = newTransfer();

    assertThat(transfer.operationId("DEBIT")).isEqualTo(transfer.operationId("DEBIT"));
    assertThat(transfer.operationId("DEBIT")).isNotEqualTo(transfer.operationId("CREDIT"));
    assertThat(transfer.operationId("DEBIT")).isNotEqualTo(newTransfer().operationId("DEBIT"));
  }

  @Test
  void visibleOnlyToSenderAndReceiver() {
    Transfer transfer = newTransfer();

    assertThat(transfer.isVisibleTo(sender)).isTrue();
    assertThat(transfer.isVisibleTo(receiver)).isTrue();
    assertThat(transfer.isVisibleTo(UUID.randomUUID())).isFalse();
  }
}
