package com.zerosum.payment.fee;

import com.zerosum.payment.domain.TransferType;
import org.springframework.stereotype.Component;

/**
 * Picks the fee strategy. Account tier wins over transfer type: a PREMIUM source account always
 * gets premium pricing.
 */
@Component
public class FeeStrategyResolver {

  static final String PREMIUM = "PREMIUM";

  private final DomesticFeeStrategy domestic;
  private final InternationalFeeStrategy international;
  private final PremiumFeeStrategy premium;

  public FeeStrategyResolver(
      DomesticFeeStrategy domestic,
      InternationalFeeStrategy international,
      PremiumFeeStrategy premium) {
    this.domestic = domestic;
    this.international = international;
    this.premium = premium;
  }

  public FeeStrategy resolve(String sourceAccountType, TransferType type) {
    if (PREMIUM.equals(sourceAccountType)) {
      return premium;
    }
    return type == TransferType.INTERNATIONAL ? international : domestic;
  }
}
