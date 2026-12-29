package com.cymbalvault.pricing.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One price of the same model in one market, in its currency, and whether it counted.
 *
 * @param grade null when the condition is unknown
 */
public record Evidence(
    Source source,
    PriceKind kind,
    String title,
    String url,
    BigDecimal price,
    String grade,
    LocalDate day,
    Use use) {

  public enum Source {
    /** The owner sold it. */
    OWN_SALE,
    /** The owner entered it for this. */
    ENTERED,
    /** The owner entered it for a valuation. */
    VALUATION
  }

  public enum Use {
    COUNTED,
    /** The same one is there with a later day. */
    DUPLICATE,
    /** Older than two years, and not needed or not enough. */
    TOO_OLD,
    /** Its condition is too far from that of the cymbal. */
    OTHER_CONDITION,
    /** There are enough sales, so asking prices don't count. */
    ONLY_ASKED,
    /** The price of a new one is only there for comparison. */
    NEW_PRICE
  }

  Evidence as(Use other) {
    return new Evidence(source, kind, title, url, price, grade, day, other);
  }

  boolean counted() {
    return use == Use.COUNTED;
  }
}
