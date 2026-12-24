package com.cymbalvault.acquisition.domain;

import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.math.BigDecimal;
import java.util.Optional;

/**
 * What was paid, all in the original currency. Null means "not known", which is not the same as
 * zero. The currency is null exactly when no amount is known.
 */
public record Cost(
    String currency, BigDecimal price, BigDecimal shipping, BigDecimal feesAndTaxes) {

  public static final Cost UNKNOWN = new Cost(null, null, null, null);

  public Cost {
    if (price == null && shipping == null && feesAndTaxes == null) {
      currency = null;
    } else if (currency == null) {
      throw new RuleViolationException("currency_required", "Choose the currency of the amounts");
    } else {
      price = normalized(price, currency);
      shipping = normalized(shipping, currency);
      feesAndTaxes = normalized(feesAndTaxes, currency);
    }
  }

  /** Everything known to have been paid. Without a price there is no meaningful total. */
  public Optional<Money> total() {
    if (price == null) {
      return Optional.empty();
    }
    return Optional.of(new Money(price.add(orZero(shipping)).add(orZero(feesAndTaxes)), currency));
  }

  private static BigDecimal normalized(BigDecimal amount, String currency) {
    return amount == null ? null : new Money(amount, currency).amount();
  }

  private static BigDecimal orZero(BigDecimal amount) {
    return amount == null ? BigDecimal.ZERO : amount;
  }
}
