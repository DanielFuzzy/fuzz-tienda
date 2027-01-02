package com.cymbalvault.marketwatch.domain;

import com.cymbalvault.marketwatch.domain.ImportQuote.Box;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

/**
 * What the owner says about a find for its import quote, in place of what was read or estimated.
 * The owner's own data, so it stays when the provider's content has to be removed. Any field may be
 * empty, and then the estimate counts again.
 *
 * @param box null, or all three sides in centimetres
 * @param madeIn ISO 3166 code of the country of manufacture
 */
public record QuoteCorrection(
    UUID offerId,
    BigDecimal diameterInches,
    Integer grams,
    Box box,
    String madeIn,
    Instant changedAt) {

  private static final BigDecimal SMALLEST = new BigDecimal("4");
  private static final BigDecimal LARGEST = new BigDecimal("40");
  private static final BigDecimal LONGEST_SIDE = new BigDecimal("300");

  public QuoteCorrection {
    if (diameterInches != null) {
      if (diameterInches.compareTo(SMALLEST) < 0 || diameterInches.compareTo(LARGEST) > 0) {
        throw new RuleViolationException(
            "scout_quote_diameter", "The diameter goes from 4 to 40 inches");
      }
      diameterInches = diameterInches.setScale(1, RoundingMode.HALF_UP);
    }
    if (grams != null && (grams < 10 || grams > 100_000)) {
      throw new RuleViolationException(
          "scout_quote_weight", "The weight goes from 10 to 100,000 grams");
    }
    if (box != null) {
      for (BigDecimal side : new BigDecimal[] {box.length(), box.width(), box.height()}) {
        if (side.compareTo(LONGEST_SIDE) > 0) {
          throw new RuleViolationException(
              "scout_quote_box", "Each side of the box goes up to 300 cm");
        }
      }
      box =
          new Box(
              box.length().setScale(1, RoundingMode.HALF_UP),
              box.width().setScale(1, RoundingMode.HALF_UP),
              box.height().setScale(1, RoundingMode.HALF_UP));
    }
    if (madeIn != null) {
      madeIn = madeIn.strip().toUpperCase(Locale.ROOT);
      if (madeIn.isEmpty()) {
        madeIn = null;
      } else if (!madeIn.matches("[A-Z]{2}")) {
        throw new RuleViolationException(
            "scout_quote_country", "The country of manufacture needs a two-letter code");
      }
    }
  }

  /** The sides of a box, or nothing when none is given; anything in between is refused. */
  public static Box box(BigDecimal length, BigDecimal width, BigDecimal height) {
    if (length == null && width == null && height == null) {
      return null;
    }
    if (length == null || width == null || height == null) {
      throw new RuleViolationException("scout_quote_box_sides", "Give all three sides of the box");
    }
    if (length.signum() <= 0 || width.signum() <= 0 || height.signum() <= 0) {
      throw new RuleViolationException("scout_quote_box", "Each side of the box goes up to 300 cm");
    }
    return new Box(length, width, height);
  }

  public boolean empty() {
    return diameterInches == null && grams == null && box == null && madeIn == null;
  }
}
