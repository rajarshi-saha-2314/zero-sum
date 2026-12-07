package com.zerosum.payment.fee;

import com.zerosum.common.money.Money;
import com.zerosum.payment.domain.TransferType;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;

/** Premium perk: domestic transfers are free, international ones are discounted. */
@Component
public class PremiumFeeStrategy implements FeeStrategy {

  private final InternationalFeeStrategy international;
  private final BigDecimal payableFraction;

  public PremiumFeeStrategy(InternationalFeeStrategy international, FeeProperties properties) {
    this.international = international;
    this.payableFraction = BigDecimal.ONE.subtract(properties.premium().internationalDiscount());
  }

  @Override
  public Money calculate(Money amount, TransferType type) {
    if (type == TransferType.DOMESTIC) {
      return Money.zero(amount.currency());
    }
    return international.calculate(amount, type).times(payableFraction);
  }
}
