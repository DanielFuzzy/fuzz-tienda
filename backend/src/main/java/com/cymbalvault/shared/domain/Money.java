package com.cymbalvault.shared.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Currency;

/** A non-negative amount with as many decimals as its currency has. */
public record Money(BigDecimal amount, String currency) {

  private static final BigDecimal LIMIT = new BigDecimal("1000000000");

  public Money {
    int decimals = currency(currency).getDefaultFractionDigits();
    if (amount.signum() < 0 || amount.compareTo(LIMIT) >= 0) {
      throw new RuleViolationException("amount_out_of_range", "Amounts go from 0 to 999,999,999");
    }
    if (amount.stripTrailingZeros().scale() > decimals) {
      throw new RuleViolationException(
          "amount_too_precise",
          "Amounts in " + currency + " have at most " + decimals + " decimals");
    }
    amount = amount.setScale(decimals);
  }

  /** Finds an ISO 4217 currency, past ones such as DEM included. */
  public static Currency currency(String code) {
    try {
      Currency found = Currency.getInstance(code);
      if (found.getDefaultFractionDigits() >= 0) {
        return found;
      }
    } catch (IllegalArgumentException _) {
      // Reported below, together with codes such as XXX that are not money.
    }
    throw new RuleViolationException("currency_unknown", "Unknown currency " + code);
  }

  /** Rounds half up to the decimals of the target currency. */
  public Money convert(BigDecimal rate, String target) {
    int decimals = currency(target).getDefaultFractionDigits();
    return new Money(amount.multiply(rate).setScale(decimals, RoundingMode.HALF_UP), target);
  }
}
