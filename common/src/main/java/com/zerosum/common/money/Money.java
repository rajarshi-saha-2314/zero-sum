package com.zerosum.common.money;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Currency;
import java.util.Objects;

/**
 * Immutable, currency-aware monetary amount. Never uses floating point.
 *
 * <p>The amount is always normalised to the currency's minor-unit scale (2 for INR), so {@code
 * equals} is safe: {@code BigDecimal.equals} compares scale, and every Money has the same scale for
 * its currency. Input with more decimals than the currency allows is rejected rather than silently
 * rounded; only explicit calculations (such as fees) round, using banker's rounding.
 */
public record Money(BigDecimal amount, Currency currency) implements Comparable<Money> {

  public static final Currency INR = Currency.getInstance("INR");

  /** Banker's rounding avoids systematic upward bias when many fees are rounded. */
  public static final RoundingMode ROUNDING = RoundingMode.HALF_EVEN;

  public Money {
    Objects.requireNonNull(amount, "amount");
    Objects.requireNonNull(currency, "currency");
    try {
      amount = amount.setScale(currency.getDefaultFractionDigits(), RoundingMode.UNNECESSARY);
    } catch (ArithmeticException e) {
      throw new IllegalArgumentException(
          "Amount " + amount.toPlainString() + " has more decimals than " + currency + " allows");
    }
  }

  public static Money of(BigDecimal amount, Currency currency) {
    return new Money(amount, currency);
  }

  public static Money of(String amount, Currency currency) {
    return new Money(new BigDecimal(amount), currency);
  }

  public static Money inr(String amount) {
    return of(amount, INR);
  }

  public static Money inr(BigDecimal amount) {
    return of(amount, INR);
  }

  public static Money zero(Currency currency) {
    return new Money(BigDecimal.ZERO, currency);
  }

  public Money plus(Money other) {
    requireSameCurrency(other);
    return new Money(amount.add(other.amount), currency);
  }

  public Money minus(Money other) {
    requireSameCurrency(other);
    return new Money(amount.subtract(other.amount), currency);
  }

  /**
   * Multiplies and rounds to the currency scale, e.g. {@code amount.times(new
   * BigDecimal("0.005"))}.
   */
  public Money times(BigDecimal factor) {
    BigDecimal result =
        amount.multiply(factor).setScale(currency.getDefaultFractionDigits(), ROUNDING);
    return new Money(result, currency);
  }

  public Money negate() {
    return new Money(amount.negate(), currency);
  }

  public boolean isPositive() {
    return amount.signum() > 0;
  }

  public boolean isNegative() {
    return amount.signum() < 0;
  }

  public boolean isZero() {
    return amount.signum() == 0;
  }

  public boolean isGreaterThan(Money other) {
    return compareTo(other) > 0;
  }

  public boolean isLessThan(Money other) {
    return compareTo(other) < 0;
  }

  @Override
  public int compareTo(Money other) {
    requireSameCurrency(other);
    return amount.compareTo(other.amount);
  }

  private void requireSameCurrency(Money other) {
    Objects.requireNonNull(other, "other");
    if (!currency.equals(other.currency)) {
      throw new IllegalArgumentException(
          "Currency mismatch: " + currency + " vs " + other.currency);
    }
  }

  @Override
  public String toString() {
    return currency.getCurrencyCode() + " " + amount.toPlainString();
  }
}
