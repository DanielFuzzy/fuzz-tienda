package com.cymbalvault.pricing.domain;

import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shared.domain.Text;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * What the owner says a find would sell for. It is the owner's word and no sale, so it never counts
 * as evidence for a suggested price.
 *
 * @param id of the find
 * @param cymbal what it is, as far as it was known
 */
public record OwnPrice(
    UUID id, Market market, BigDecimal price, Likeness.Known cymbal, Instant setAt) {

  public OwnPrice {
    Objects.requireNonNull(id);
    Objects.requireNonNull(market);
    price = new Money(price, market.currency()).amount();
    if (price.signum() == 0) {
      throw new RuleViolationException("price_zero", "The price must be more than zero");
    }
    cymbal =
        new Likeness.Known(
            Text.optional(cymbal.manufacturer(), "Manufacturer", 120),
            Text.optional(cymbal.productLine(), "Product line", 120),
            Text.optional(cymbal.modelName(), "Model name", 120),
            Text.optional(cymbal.type(), "Type", 20),
            cymbal.diameterInches());
  }
}
