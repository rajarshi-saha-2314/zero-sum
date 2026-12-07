package com.zerosum.payment.fee;

import static org.assertj.core.api.Assertions.assertThat;

import com.zerosum.common.money.Money;
import com.zerosum.payment.domain.TransferType;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class FeeStrategyTest {

  // Same tariff as application.yml.
  private static final FeeProperties TARIFF =
      new FeeProperties(
          new FeeProperties.Domestic(
              new BigDecimal("0.001"), new BigDecimal("2.00"), new BigDecimal("25.00")),
          new FeeProperties.International(new BigDecimal("0.01"), new BigDecimal("50.00")),
          new FeeProperties.Premium(new BigDecimal("0.50")));

  private final DomesticFeeStrategy domestic = new DomesticFeeStrategy(TARIFF);
  private final InternationalFeeStrategy international = new InternationalFeeStrategy(TARIFF);
  private final PremiumFeeStrategy premium = new PremiumFeeStrategy(international, TARIFF);
  private final FeeStrategyResolver resolver =
      new FeeStrategyResolver(domestic, international, premium);

  @ParameterizedTest(name = "domestic fee on {0} is {1}")
  @CsvSource({
    "100.00, 2.00", // 0.10 -> raised to the minimum
    "2000.00, 2.00", // exactly the minimum
    "10000.00, 10.00", // plain 0.1%
    "12345.67, 12.35", // 12.34567 rounded half-even to paise
    "25000.00, 25.00", // exactly the maximum
    "200000.00, 25.00" // 200 -> capped at the maximum
  })
  void domesticIsClampedPercentage(String amount, String expectedFee) {
    assertThat(domestic.calculate(Money.inr(amount), TransferType.DOMESTIC))
        .isEqualTo(Money.inr(expectedFee));
  }

  @ParameterizedTest(name = "international fee on {0} is {1}")
  @CsvSource({"100.00, 51.00", "10000.00, 150.00", "200000.00, 2050.00"})
  void internationalIsPercentagePlusFlat(String amount, String expectedFee) {
    assertThat(international.calculate(Money.inr(amount), TransferType.INTERNATIONAL))
        .isEqualTo(Money.inr(expectedFee));
  }

  @Test
  void premiumDomesticIsFree() {
    assertThat(premium.calculate(Money.inr("50000.00"), TransferType.DOMESTIC))
        .isEqualTo(Money.inr("0.00"));
  }

  @Test
  void premiumInternationalIsHalfPrice() {
    assertThat(premium.calculate(Money.inr("10000.00"), TransferType.INTERNATIONAL))
        .isEqualTo(Money.inr("75.00"));
    // 51.00 / 2
    assertThat(premium.calculate(Money.inr("100.00"), TransferType.INTERNATIONAL))
        .isEqualTo(Money.inr("25.50"));
  }

  @Test
  void resolverPicksByAccountTierThenTransferType() {
    assertThat(resolver.resolve("SAVINGS", TransferType.DOMESTIC)).isSameAs(domestic);
    assertThat(resolver.resolve("CURRENT", TransferType.INTERNATIONAL)).isSameAs(international);
    assertThat(resolver.resolve("PREMIUM", TransferType.DOMESTIC)).isSameAs(premium);
    assertThat(resolver.resolve("PREMIUM", TransferType.INTERNATIONAL)).isSameAs(premium);
  }
}
