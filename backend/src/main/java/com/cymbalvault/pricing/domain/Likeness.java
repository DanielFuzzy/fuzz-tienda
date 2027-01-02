package com.cymbalvault.pricing.domain;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Optional;

/** How close a cymbal that was sold is to another one, the closest first. Fixed rules, no AI. */
public enum Likeness {
  SAME_MODEL,
  SAME_LINE,
  SAME_MAKER,
  SAME_KIND;

  private static final BigDecimal NEAR = BigDecimal.ONE;

  /** A cymbal as far as it is known. Null is unknown, and never like anything. */
  public record Known(
      String manufacturer,
      String productLine,
      String modelName,
      String type,
      BigDecimal diameterInches) {

    /** For example "Zildjian A Custom Crash 18″", or null when nothing names it. */
    public String displayName() {
      StringBuilder name = new StringBuilder();
      for (String part : new String[] {manufacturer, productLine, modelName}) {
        if (part != null && !part.isBlank()) {
          name.append(name.isEmpty() ? "" : " ").append(part.strip());
        }
      }
      if (name.isEmpty()) {
        return null;
      }
      return diameterInches == null
          ? name.toString()
          : name + " " + diameterInches.stripTrailingZeros().toPlainString() + "″";
    }
  }

  /** Nothing for another type, or more than an inch larger or smaller. */
  public static Optional<Likeness> between(Known one, Known other) {
    if (!same(one.type(), other.type())
        || one.diameterInches() == null
        || other.diameterInches() == null
        || one.diameterInches().subtract(other.diameterInches()).abs().compareTo(NEAR) > 0) {
      return Optional.empty();
    }
    if (!same(one.manufacturer(), other.manufacturer())) {
      return Optional.of(SAME_KIND);
    }
    if (!same(one.productLine(), other.productLine())) {
      return Optional.of(SAME_MAKER);
    }
    return Optional.of(
        same(one.modelName(), other.modelName())
                && one.diameterInches().compareTo(other.diameterInches()) == 0
            ? SAME_MODEL
            : SAME_LINE);
  }

  private static boolean same(String one, String other) {
    return one != null
        && other != null
        && one.strip().toLowerCase(Locale.ROOT).equals(other.strip().toLowerCase(Locale.ROOT));
  }
}
