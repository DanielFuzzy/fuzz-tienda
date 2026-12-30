package com.cymbalvault.pricing.domain;

import com.cymbalvault.pricing.domain.PriceSuggestion.Inputs;
import com.cymbalvault.shared.domain.Money;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * A cymbal that is not registered yet, as far as it matters for its price.
 *
 * @param grade null while its condition is unknown
 * @param defects how many are known
 * @param paid null when nothing is known about it
 */
public record PriceDraft(UUID id, ModelIdentity model, String grade, int defects, Paid paid) {

  /** Null is unknown. All in one currency. */
  public record Paid(
      LocalDate acquiredOn,
      String currency,
      BigDecimal price,
      BigDecimal shipping,
      BigDecimal feesAndTaxes) {

    public Paid {
      if (currency != null) {
        price = amount(price, currency);
        shipping = amount(shipping, currency);
        feesAndTaxes = amount(feesAndTaxes, currency);
      }
    }

    private static BigDecimal amount(BigDecimal value, String currency) {
      return value == null ? null : new Money(value, currency).amount();
    }

    /** Null without a price. */
    public Money total() {
      return price == null || currency == null
          ? null
          : new Money(price.add(orZero(shipping)).add(orZero(feesAndTaxes)), currency);
    }

    public boolean complete() {
      return shipping != null && feesAndTaxes != null;
    }

    private static BigDecimal orZero(BigDecimal value) {
      return value == null ? BigDecimal.ZERO : value;
    }
  }

  /** Whether a price that was made for this still fits. What it cost changes nothing about that. */
  public boolean fits(Inputs inputs) {
    return inputs.isFor(model.key(), grade, defects);
  }
}
