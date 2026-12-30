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
 * A price that the owner or a search found in a market, for the same model unless its origin says
 * otherwise.
 *
 * @param modelKey what a search was about, see {@link ModelIdentity#key}. Null for one that was
 *     entered: it counts for the model of its cymbal
 * @param grade the condition of that cymbal, or null when it is unknown
 * @param offered that cymbal in the words of the page, or null
 * @param place where it is offered, or null
 */
public record MarketPrice(
    UUID id,
    UUID cymbalId,
    String modelKey,
    Origin origin,
    Market market,
    PriceKind kind,
    String title,
    String url,
    BigDecimal price,
    String grade,
    String offered,
    String place,
    LocalDate seenOn,
    Instant recordedAt) {

  public enum Origin {
    /** By the owner. */
    ENTERED,
    /** Found on the web for the same model. */
    WEB,
    /** Found on the web for a similar one. */
    WEB_SIMILAR
  }

  public MarketPrice {
    Objects.requireNonNull(origin);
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
