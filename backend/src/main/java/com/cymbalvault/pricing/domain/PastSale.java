package com.cymbalvault.pricing.domain;

import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shared.domain.Text;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/**
 * A sale from before the vault. The cymbal is gone and was never registered, so only its model is
 * known.
 *
 * @param title what the owner called it
 * @param sourceRow the row of the owner's list
 * @param grade null when the condition is unknown
 * @param paid what it cost the owner, or null when it is unknown. Never zero
 */
public record PastSale(
    UUID id,
    UUID modelId,
    String title,
    String sourceRow,
    Market market,
    LocalDate soldOn,
    BigDecimal price,
    String grade,
    LocalDate boughtOn,
    BigDecimal paid,
    Instant recordedAt) {

  public PastSale {
    Objects.requireNonNull(modelId);
    Objects.requireNonNull(market);
    Objects.requireNonNull(soldOn);
    title = Text.required(title, "Title", 300);
    sourceRow = Text.required(sourceRow, "Row", 500);
    price = positive(price, market);
    paid = paid == null ? null : positive(paid, market);
    if (boughtOn != null && boughtOn.isAfter(soldOn)) {
      throw new RuleViolationException(
          "sold_before_bought", "It can’t have been sold before it was bought");
    }
  }

  private static BigDecimal positive(BigDecimal amount, Market market) {
    BigDecimal checked = new Money(amount, market.currency()).amount();
    if (checked.signum() == 0) {
      throw new RuleViolationException("price_zero", "The price must be more than zero");
    }
    return checked;
  }
}
