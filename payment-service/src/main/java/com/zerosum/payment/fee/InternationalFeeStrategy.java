package com.zerosum.payment.fee;

import com.zerosum.common.money.Money;
import com.zerosum.payment.domain.TransferType;
import org.springframework.stereotype.Component;

/** rate × amount + a flat charge (cross-border handling). */
@Component
public class InternationalFeeStrategy implements FeeStrategy {

  private final FeeProperties.International tariff;

  public InternationalFeeStrategy(FeeProperties properties) {
    this.tariff = properties.international();
  }

  @Override
  public Money calculate(Money amount, TransferType type) {
    return amount.times(tariff.rate()).plus(Money.of(tariff.flat(), amount.currency()));
  }
}
