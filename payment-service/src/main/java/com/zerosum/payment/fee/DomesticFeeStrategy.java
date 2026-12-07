package com.zerosum.payment.fee;

import com.zerosum.common.money.Money;
import com.zerosum.payment.domain.TransferType;
import org.springframework.stereotype.Component;

/** rate × amount, but never below the minimum or above the maximum. */
@Component
public class DomesticFeeStrategy implements FeeStrategy {

  private final FeeProperties.Domestic tariff;

  public DomesticFeeStrategy(FeeProperties properties) {
    this.tariff = properties.domestic();
  }

  @Override
  public Money calculate(Money amount, TransferType type) {
    Money fee = amount.times(tariff.rate());
    Money minimum = Money.of(tariff.minimum(), amount.currency());
    Money maximum = Money.of(tariff.maximum(), amount.currency());
    if (fee.isLessThan(minimum)) {
      return minimum;
    }
    return fee.isGreaterThan(maximum) ? maximum : fee;
  }
}
