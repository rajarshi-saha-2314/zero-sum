package com.zerosum.account.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.zerosum.account.support.IntegrationTest;
import com.zerosum.common.exception.ErrorCode;
import com.zerosum.common.exception.ZeroSumException;
import com.zerosum.common.money.Money;
import com.zerosum.web.security.CurrentUser;
import java.math.BigDecimal;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** The headline race-condition test from the spec. */
class BalanceConcurrencyIT extends IntegrationTest {

  private static final int THREADS = 100;

  @Test
  void hundredConcurrentWithdrawalsOfTenFromFiveHundred_exactlyFiftySucceed() throws Exception {
    CurrentUser owner = newCustomer();
    UUID accountId = openAccount(owner, "500.00").id();
    BigDecimal sumBefore = accountRepository.sumOfAllBalances();

    AtomicInteger succeeded = new AtomicInteger();
    AtomicInteger insufficientFunds = new AtomicInteger();
    Queue<Throwable> unexpected = new ConcurrentLinkedQueue<>();

    ExecutorService pool = Executors.newFixedThreadPool(THREADS);
    CountDownLatch ready = new CountDownLatch(THREADS);
    CountDownLatch go = new CountDownLatch(1);
    for (int i = 0; i < THREADS; i++) {
      pool.submit(
          () -> {
            ready.countDown();
            try {
              go.await(); // release all threads at the same instant to maximise contention
              balanceService.withdraw(owner, accountId, Money.inr("10.00"), UUID.randomUUID());
              succeeded.incrementAndGet();
            } catch (ZeroSumException e) {
              if (e.errorCode() == ErrorCode.INSUFFICIENT_FUNDS) {
                insufficientFunds.incrementAndGet();
              } else {
                unexpected.add(e);
              }
            } catch (Throwable t) {
              unexpected.add(t);
            }
          });
    }
    ready.await();
    go.countDown();
    pool.shutdown();
    assertThat(pool.awaitTermination(2, TimeUnit.MINUTES)).isTrue();

    assertThat(unexpected).isEmpty();
    assertThat(succeeded).hasValue(50);
    assertThat(insufficientFunds).hasValue(50);
    assertThat(balanceOf(accountId)).isEqualTo(Money.inr("0.00"));
    // Every rupee withdrawn went back to CASH-0000: the system total did not change.
    assertThat(accountRepository.sumOfAllBalances()).isEqualByComparingTo(sumBefore);
  }
}
