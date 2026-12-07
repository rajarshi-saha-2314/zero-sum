package com.zerosum.account.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zerosum.common.exception.ErrorCode;
import com.zerosum.common.exception.ZeroSumException;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

class OptimisticLockRetryTest {

  private final OptimisticLockRetry retry = new OptimisticLockRetry(3, Duration.ZERO);

  @Test
  void returnsImmediatelyWhenNoConflict() {
    AtomicInteger calls = new AtomicInteger();
    assertThat(retry.execute(() -> calls.incrementAndGet())).isEqualTo(1);
    assertThat(calls).hasValue(1);
  }

  @Test
  void retriesConflictsUntilSuccess() {
    AtomicInteger calls = new AtomicInteger();
    String result =
        retry.execute(
            () -> {
              if (calls.incrementAndGet() < 3) {
                throw conflict();
              }
              return "ok";
            });
    assertThat(result).isEqualTo("ok");
    assertThat(calls).hasValue(3);
  }

  @Test
  void givesUpAfterThreeRetries() {
    AtomicInteger calls = new AtomicInteger();
    assertThatThrownBy(
            () ->
                retry.execute(
                    () -> {
                      calls.incrementAndGet();
                      throw conflict();
                    }))
        .isInstanceOf(ZeroSumException.class)
        .extracting(e -> ((ZeroSumException) e).errorCode())
        .isEqualTo(ErrorCode.CONCURRENT_MODIFICATION);
    assertThat(calls).as("1 attempt + 3 retries").hasValue(4);
  }

  @Test
  void doesNotRetryOtherFailures() {
    AtomicInteger calls = new AtomicInteger();
    assertThatThrownBy(
            () ->
                retry.execute(
                    () -> {
                      calls.incrementAndGet();
                      throw new ZeroSumException(ErrorCode.INSUFFICIENT_FUNDS, "no");
                    }))
        .isInstanceOf(ZeroSumException.class);
    assertThat(calls).hasValue(1);
  }

  private static ObjectOptimisticLockingFailureException conflict() {
    return new ObjectOptimisticLockingFailureException(Object.class, "id");
  }
}
