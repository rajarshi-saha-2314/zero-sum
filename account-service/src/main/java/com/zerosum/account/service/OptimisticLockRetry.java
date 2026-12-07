package com.zerosum.account.service;

import com.zerosum.common.exception.ErrorCode;
import com.zerosum.common.exception.ZeroSumException;
import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Component;

/**
 * Re-runs an action that lost an optimistic-lock race (another transaction bumped the row's
 * {@code @Version} first). Each attempt must be a <b>whole new transaction</b>, because the failed
 * one is rolled back and its entities are stale; callers pass a lambda that opens one.
 *
 * <p>Bounded on purpose: after {@code maxRetries} we fail with CONCURRENT_MODIFICATION instead of
 * retrying forever under heavy contention. Backoff grows linearly with random jitter so competing
 * threads don't retry in lockstep.
 */
@Component
public class OptimisticLockRetry {

  private static final Logger log = LoggerFactory.getLogger(OptimisticLockRetry.class);

  private final int maxRetries;
  private final Duration backoff;

  public OptimisticLockRetry(
      @Value("${zerosum.retry.optimistic.max-retries:3}") int maxRetries,
      @Value("${zerosum.retry.optimistic.backoff:PT0.05S}") Duration backoff) {
    this.maxRetries = maxRetries;
    this.backoff = backoff;
  }

  public <T> T execute(Supplier<T> action) {
    for (int attempt = 0; ; attempt++) {
      try {
        return action.get();
      } catch (OptimisticLockingFailureException e) {
        if (attempt >= maxRetries) {
          throw new ZeroSumException(
              ErrorCode.CONCURRENT_MODIFICATION,
              "The account was modified concurrently; please retry");
        }
        log.debug("Optimistic lock conflict, retry {}/{}", attempt + 1, maxRetries);
        sleep(attempt + 1);
      }
    }
  }

  private void sleep(int retryNumber) {
    long base = backoff.toMillis() * retryNumber;
    long jitter = base == 0 ? 0 : ThreadLocalRandom.current().nextLong(base / 2 + 1);
    try {
      Thread.sleep(base + jitter);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new ZeroSumException(ErrorCode.INTERNAL_ERROR, "Interrupted while retrying");
    }
  }
}
