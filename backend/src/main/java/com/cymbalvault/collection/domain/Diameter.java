package com.cymbalvault.collection.domain;

import com.cymbalvault.shared.domain.RuleViolationException;
import java.math.BigDecimal;
import java.math.RoundingMode;

/** Nominal diameter in inches, the unit cymbals are sold in, to at most two decimals. */
public record Diameter(BigDecimal inches) {

  private static final BigDecimal MIN = new BigDecimal("4");
  private static final BigDecimal MAX = new BigDecimal("80");

  public Diameter {
    if (inches == null) {
      throw new RuleViolationException("diameter_required", "Diameter is required");
    }
    if (inches.compareTo(MIN) < 0 || inches.compareTo(MAX) > 0) {
      throw new RuleViolationException(
          "diameter_out_of_range", "Diameter must be between 4 and 80 inches");
    }
    if (inches.stripTrailingZeros().scale() > 2) {
      throw new RuleViolationException(
          "diameter_too_precise", "Diameter can have at most two decimals");
    }
    inches = inches.setScale(2, RoundingMode.UNNECESSARY);
  }
}
