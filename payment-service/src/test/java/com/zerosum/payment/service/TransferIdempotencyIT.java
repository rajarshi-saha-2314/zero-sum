package com.zerosum.payment.service;

import static com.zerosum.payment.support.FakeAccountClient.DEBIT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zerosum.common.exception.ErrorCode;
import com.zerosum.common.exception.ZeroSumException;
import com.zerosum.common.money.Money;
import com.zerosum.payment.controller.dto.TransferDtos.CreateTransferRequest;
import com.zerosum.payment.domain.TransferStatus;
import com.zerosum.payment.domain.TransferType;
import com.zerosum.payment.support.FakeAccountClient.FakeAccount;
import com.zerosum.payment.support.IntegrationTest;
import com.zerosum.web.security.CurrentUser;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TransferIdempotencyIT extends IntegrationTest {

  private CurrentUser alice;
  private FakeAccount aliceAccount;
  private FakeAccount bobAccount;

  @BeforeEach
  void setUp() {
    alice = newCustomer();
    aliceAccount = openAccount(alice, "10000.00");
    bobAccount = openAccount(newCustomer(), "0.00");
  }

  @Test
  void retryWithSameKeyReturnsTheSameTransferWithoutMovingMoneyAgain() {
    UUID key = UUID.randomUUID();
    CreateTransferRequest request =
        request(aliceAccount, bobAccount, "1000.00", TransferType.DOMESTIC);

    TransferService.CreateResult first = send(alice, request, key);
    TransferService.CreateResult second = send(alice, request, key);

    assertThat(first.replayed()).isFalse();
    assertThat(second.replayed()).isTrue();
    assertThat(second.transfer().id()).isEqualTo(first.transfer().id());
    assertThat(second.transfer().status()).isEqualTo(TransferStatus.COMPLETED);
    assertThat(accounts.callsTo(DEBIT)).isEqualTo(1);
    assertThat(accounts.balanceOf(aliceAccount)).isEqualTo(Money.inr("8998.00"));
  }

  @Test
  void sameKeyWithADifferentRequestIsAConflict() {
    UUID key = UUID.randomUUID();
    send(alice, request(aliceAccount, bobAccount, "1000.00", TransferType.DOMESTIC), key);

    assertThatThrownBy(
            () ->
                send(
                    alice,
                    request(aliceAccount, bobAccount, "2000.00", TransferType.DOMESTIC),
                    key))
        .isInstanceOfSatisfying(
            ZeroSumException.class,
            e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.IDEMPOTENCY_CONFLICT));
    assertThat(accounts.balanceOf(aliceAccount)).isEqualTo(Money.inr("8998.00"));
  }

  @Test
  void tenConcurrentRequestsWithOneKeyCreateExactlyOneTransfer() throws Exception {
    int threads = 10;
    UUID key = UUID.randomUUID();
    CreateTransferRequest request =
        request(aliceAccount, bobAccount, "1000.00", TransferType.DOMESTIC);
    CountDownLatch start = new CountDownLatch(1);
    List<Callable<TransferService.CreateResult>> tasks = new ArrayList<>();
    for (int i = 0; i < threads; i++) {
      tasks.add(
          () -> {
            start.await();
            return send(alice, request, key);
          });
    }

    List<TransferService.CreateResult> results = new ArrayList<>();
    try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
      List<Future<TransferService.CreateResult>> futures = new ArrayList<>();
      for (Callable<TransferService.CreateResult> task : tasks) {
        futures.add(pool.submit(task));
      }
      start.countDown();
      for (Future<TransferService.CreateResult> future : futures) {
        results.add(future.get());
      }
    }

    Set<UUID> ids = results.stream().map(r -> r.transfer().id()).collect(Collectors.toSet());
    assertThat(ids).hasSize(1);
    assertThat(results.stream().filter(r -> !r.replayed())).hasSize(1);
    assertThat(accounts.callsTo(DEBIT)).isEqualTo(1);
    assertThat(accounts.balanceOf(aliceAccount)).isEqualTo(Money.inr("8998.00"));
    assertThat(accounts.balanceOf(bobAccount)).isEqualTo(Money.inr("1000.00"));
  }
}
