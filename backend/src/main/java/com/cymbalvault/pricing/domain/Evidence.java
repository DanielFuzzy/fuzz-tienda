package com.cymbalvault.pricing.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One price of the same or a similar model in one market, in its currency, and whether it counted.
 *
 * @param grade null when the condition is unknown
 * @param offered the cymbal in the words of the page, or null
 * @param place where it is offered, or null
 */
public record Evidence(
    Source source,
    PriceKind kind,
    String title,
    String url,
    BigDecimal price,
    String grade,
    LocalDate day,
    String offered,
    String place,
    Use use) {

  /** Without what only pages on the web tell. */
  public Evidence(
      Source source,
      PriceKind kind,
      String title,
      String url,
      BigDecimal price,
      String grade,
      LocalDate day,
      Use use) {
    this(source, kind, title, url, price, grade, day, null, null, use);
  }

  public enum Source {
    /** The owner sold it. */
    OWN_SALE,
    /** The owner entered it for this. */
    ENTERED,
    /** The owner entered it for a valuation. */
    VALUATION,
    /** A search on the web found it. */
    WEB,
    /** A search on the web found it, for a similar model. */
    WEB_SIMILAR,
    /** The owner sold another model of the same type and about the same size. */
    RELATED_SALE
  }

  public enum Use {
    COUNTED,
    /** The same one is there with a later day. */
    DUPLICATE,
    /** Older than two years, and not needed or not enough. */
    TOO_OLD,
    /** Its condition is too far from that of the cymbal. */
    OTHER_CONDITION,
    /** There are enough sales, so asking prices only keep the price from being too high. */
    ONLY_ASKED,
    /** It is for a similar model, and there are enough prices without it or not enough with it. */
    OTHER_MODEL,
    /** The price of a new one is only there for comparison. */
    NEW_PRICE,
    /** The price of a new one counted, with the part of it that a used one is worth. */
    PART_OF_NEW
  }

  Evidence as(Use other) {
    return new Evidence(source, kind, title, url, price, grade, day, offered, place, other);
  }

  boolean counted() {
    return use == Use.COUNTED;
  }
}
