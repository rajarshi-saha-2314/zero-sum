package com.zerosum.payment.fee;

import com.zerosum.common.money.Money;
import com.zerosum.payment.domain.TransferType;

/**
 * Strategy pattern: one interchangeable fee rule per kind of transfer. {@link FeeStrategyResolver}
 * picks the right one, so new pricing (e.g. a student account) is a new class, not a new branch in
 * an ever-growing if/else.
 */
public interface FeeStrategy {

  /** The fee charged on top of {@code amount}; never negative. */
  Money calculate(Money amount, TransferType type);
}
