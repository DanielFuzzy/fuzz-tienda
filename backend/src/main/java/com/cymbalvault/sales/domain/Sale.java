package com.cymbalvault.sales.domain;

import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shared.domain.Text;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * A cymbal that was really sold, and for how much. The asking price is something else and is never
 * taken for it.
 *
 * @param listingId the listing that ended with it, or null
 */
public record Sale(
    UUID id, UUID cymbalId, UUID listingId, Details details, Instant recordedAt, long version) {

  /**
   * @param price what the buyer paid
   * @param costs what the owner paid for selling
   */
  public record Details(LocalDate soldOn, Money price, Costs costs, String note) {

    public Details {
      Objects.requireNonNull(soldOn);
      Objects.requireNonNull(price);
      Objects.requireNonNull(costs);
      note = Text.optional(note, "Note", 1000);
      if (price.amount().signum() == 0) {
        throw new RuleViolationException("price_zero", "The price must be more than zero");
      }
      Stream.of(costs.fees(), costs.shipping(), costs.other())
          .filter(Objects::nonNull)
          .forEach(cost -> new Money(cost, price.currency()));
    }

    /** What was left of the price after the known costs. It can be less than nothing. */
    public BigDecimal received() {
      return Stream.of(costs.fees(), costs.shipping(), costs.other())
          .filter(Objects::nonNull)
          .reduce(price.amount(), BigDecimal::subtract)
          .setScale(price.amount().scale());
    }
  }

  /** In the currency of the price. Null means unknown, which is not the same as zero. */
  public record Costs(BigDecimal fees, BigDecimal shipping, BigDecimal other) {

    public boolean complete() {
      return fees != null && shipping != null && other != null;
    }
  }
}
