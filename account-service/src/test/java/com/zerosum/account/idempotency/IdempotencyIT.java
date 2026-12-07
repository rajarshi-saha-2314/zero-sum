package com.zerosum.account.idempotency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zerosum.account.controller.dto.AccountDtos.BalanceChangeResponse;
import com.zerosum.account.support.IntegrationTest;
import com.zerosum.common.exception.ErrorCode;
import com.zerosum.common.exception.ZeroSumException;
import com.zerosum.common.money.Money;
import com.zerosum.web.security.CurrentUser;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;

class IdempotencyIT extends IntegrationTest {

  @Test
  void sameKeySentTenTimesConcurrently_movesMoneyOnce() throws Exception {
    CurrentUser owner = newCustomer();
    UUID accountId = openAccount(owner, null).id();
    UUID key = UUID.randomUUID();

    int threads = 10;
    ExecutorService pool = Executors.newFixedThreadPool(threads);
    CountDownLatch go = new CountDownLatch(1);
    List<Future<BalanceChangeResponse>> results = new ArrayList<>();
    for (int i = 0; i < threads; i++) {
      results.add(
          pool.submit(
              () -> {
                go.await();
                return balanceService.deposit(owner, accountId, Money.inr("100.00"), key);
              }));
    }
    go.countDown();
    List<BalanceChangeResponse> responses = new ArrayList<>();
    for (Future<BalanceChangeResponse> result : results) {
      responses.add(result.get());
    }
    pool.shutdown();

    assertThat(balanceOf(accountId)).isEqualTo(Money.inr("100.00"));
    // Every caller got the original response, byte for byte.
    assertThat(responses).allMatch(r -> r.equals(responses.get(0)));
    assertThat(responses.get(0).balanceAfter()).isEqualByComparingTo("100.00");
  }

  @Test
  void sameKeyWithDifferentAmount_isRejected() {
    CurrentUser owner = newCustomer();
    UUID accountId = openAccount(owner, null).id();
    UUID key = UUID.randomUUID();
    balanceService.deposit(owner, accountId, Money.inr("100.00"), key);

    assertErrorCode(
        () -> balanceService.deposit(owner, accountId, Money.inr("999.00"), key),
        ErrorCode.IDEMPOTENCY_CONFLICT);
    assertThat(balanceOf(accountId)).isEqualTo(Money.inr("100.00"));
  }

  @Test
  void sameKeyFromAnotherCustomer_isRejectedAndLeaksNothing() {
    CurrentUser alice = newCustomer();
    CurrentUser bob = newCustomer();
    UUID aliceAccount = openAccount(alice, null).id();
    UUID bobAccount = openAccount(bob, null).id();
    UUID key = UUID.randomUUID();
    balanceService.deposit(alice, aliceAccount, Money.inr("100.00"), key);

    assertErrorCode(
        () -> balanceService.deposit(bob, bobAccount, Money.inr("100.00"), key),
        ErrorCode.IDEMPOTENCY_CONFLICT);
    assertThat(balanceOf(bobAccount).isZero()).isTrue();
  }

  @Test
  void failedAttemptLeavesNoRecord_soTheSameKeyCanBeRetried() {
    CurrentUser owner = newCustomer();
    UUID accountId = openAccount(owner, "10.00").id();
    UUID key = UUID.randomUUID();

    assertErrorCode(
        () -> balanceService.withdraw(owner, accountId, Money.inr("50.00"), key),
        ErrorCode.INSUFFICIENT_FUNDS);

    balanceService.deposit(owner, accountId, Money.inr("40.00"), UUID.randomUUID());
    BalanceChangeResponse retried =
        balanceService.withdraw(owner, accountId, Money.inr("50.00"), key);

    assertThat(retried.balanceAfter()).isEqualByComparingTo("0.00");
  }

  private static void assertErrorCode(Runnable action, ErrorCode expected) {
    assertThatThrownBy(action::run)
        .isInstanceOf(ZeroSumException.class)
        .extracting(e -> ((ZeroSumException) e).errorCode())
        .isEqualTo(expected);
  }
}
