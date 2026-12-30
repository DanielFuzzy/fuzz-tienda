package com.cymbalvault.pricing.domain;

import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * What the owner made of a suggestion, or of its absence. It changes no listing.
 *
 * @param approved the price the owner wants to ask, or null after a rejection
 */
public record PriceDecision(UUID suggestionId, Kind kind, BigDecimal approved, Instant decidedAt) {

  public enum Kind {
    ACCEPTED,
    CHANGED,
    REJECTED
  }

  /**
   * @param price only for another price than the suggested one, also when none was suggested
   */
  public static PriceDecision on(
      PriceSuggestion suggestion, Kind kind, BigDecimal price, Instant now) {
    // The owner can always name a price of their own.
    if (!suggestion.hasPrice() && kind != Kind.CHANGED) {
      throw new RuleViolationException("nothing_suggested", "No price was suggested");
    }
    BigDecimal approved =
        switch (kind) {
          case ACCEPTED -> suggestion.price();
          case REJECTED -> null;
          case CHANGED -> {
            if (price == null || price.signum() == 0) {
              throw new RuleViolationException("price_zero", "The price must be more than zero");
            }
            yield new Money(price, suggestion.market().currency()).amount();
          }
        };
    return new PriceDecision(suggestion.id(), kind, approved, now);
  }
}
