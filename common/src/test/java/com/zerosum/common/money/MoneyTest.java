package com.zerosum.common.money;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.Currency;
import org.junit.jupiter.api.Test;

class MoneyTest {

  private static final Currency USD = Currency.getInstance("USD");

  @Test
  void normalisesScaleSoEqualAmountsAreEqual() {
    assertThat(Money.inr("10")).isEqualTo(Money.inr("10.00"));
    assertThat(Money.inr("10").hashCode()).isEqualTo(Money.inr("10.00").hashCode());
    assertThat(Money.inr("10").amount()).isEqualByComparingTo("10.00");
    assertThat(Money.inr("10").amount().scale()).isEqualTo(2);
  }

  @Test
  void rejectsMoreDecimalsThanTheCurrencyAllows() {
    assertThatThrownBy(() -> Money.inr("10.005"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("more decimals");
  }

  @Test
  void addsAndSubtractsExactly() {
    // The classic floating-point trap: 0.1 + 0.2 != 0.3 with double.
    assertThat(Money.inr("0.10").plus(Money.inr("0.20"))).isEqualTo(Money.inr("0.30"));
    assertThat(Money.inr("5.00").minus(Money.inr("7.50"))).isEqualTo(Money.inr("-2.50"));
  }

  @Test
  void multiplicationUsesBankersRounding() {
    // 0.5% of 101.00 = 0.505 -> rounds to the even neighbour 0.50
    assertThat(Money.inr("101.00").times(new BigDecimal("0.005"))).isEqualTo(Money.inr("0.50"));
    // 0.5% of 103.00 = 0.515 -> 0.52
    assertThat(Money.inr("103.00").times(new BigDecimal("0.005"))).isEqualTo(Money.inr("0.52"));
  }

  @Test
  void refusesToMixCurrencies() {
    Money rupees = Money.inr("1.00");
    Money dollars = Money.of("1.00", USD);
    assertThatThrownBy(() -> rupees.plus(dollars)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> rupees.compareTo(dollars))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void signAndComparisonHelpers() {
    assertThat(Money.inr("1.00").isPositive()).isTrue();
    assertThat(Money.inr("-1.00").isNegative()).isTrue();
    assertThat(Money.zero(Money.INR).isZero()).isTrue();
    assertThat(Money.inr("2.00").isGreaterThan(Money.inr("1.99"))).isTrue();
    assertThat(Money.inr("1.99").isLessThan(Money.inr("2.00"))).isTrue();
    assertThat(Money.inr("3.00").negate()).isEqualTo(Money.inr("-3.00"));
  }

  @Test
  void rendersReadably() {
    assertThat(Money.inr("1234.5")).hasToString("INR 1234.50");
  }
}
