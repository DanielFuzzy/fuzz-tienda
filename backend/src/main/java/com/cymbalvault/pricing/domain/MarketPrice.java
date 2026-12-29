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
 * A price for the same model that the owner found in a market.
 *
 * @param grade the condition of that cymbal, or null when it is unknown
 */
public record MarketPrice(
    UUID id,
    UUID cymbalId,
    Market market,
    PriceKind kind,
    String title,
    String url,
    BigDecimal price,
    String grade,
    LocalDate seenOn,
    Instant recordedAt) {

  public MarketPrice {
    Objects.requireNonNull(market);
    Objects.requireNonNull(kind);
    Objects.requireNonNull(seenOn);
    title = Text.required(title, "Title", 300);
    url = Text.webAddress(url, "The listing address");
    price = new Money(price, market.currency()).amount();
    if (price.signum() == 0) {
      throw new RuleViolationException("price_zero", "The price must be more than zero");
    }
  }
}
