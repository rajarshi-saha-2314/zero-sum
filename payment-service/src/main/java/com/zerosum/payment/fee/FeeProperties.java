package com.zerosum.payment.fee;

import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Fee tariff from {@code zerosum.fees.*}; changing prices is a config change, not a code change.
 */
@ConfigurationProperties(prefix = "zerosum.fees")
public record FeeProperties(Domestic domestic, International international, Premium premium) {

  /** {@code rate} of the amount, clamped to [minimum, maximum]. */
  public record Domestic(BigDecimal rate, BigDecimal minimum, BigDecimal maximum) {}

  /** {@code rate} of the amount plus a {@code flat} charge. */
  public record International(BigDecimal rate, BigDecimal flat) {}

  /** Premium accounts: domestic is free; international gets this fraction off (0.50 = half). */
  public record Premium(BigDecimal internationalDiscount) {}
}
