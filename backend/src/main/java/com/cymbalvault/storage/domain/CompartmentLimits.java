package com.cymbalvault.storage.domain;

import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shared.domain.Text;
import java.math.BigDecimal;

/** Limits the owner has found out. A null limit is unknown and is therefore not checked. */
public record CompartmentLimits(
    Integer maxWeightGrams, Integer maxCymbals, BigDecimal maxDiameterInches, String notes) {

  public static final CompartmentLimits UNKNOWN = new CompartmentLimits(null, null, null, null);

  public CompartmentLimits {
    if ((maxWeightGrams != null && maxWeightGrams < 1)
        || (maxCymbals != null && maxCymbals < 1)
        || (maxDiameterInches != null && maxDiameterInches.signum() <= 0)) {
      throw new RuleViolationException(
          "compartment_limit_out_of_range", "A limit must be greater than zero, or left empty");
    }
    notes = Text.optional(notes, "Notes", 2000);
  }
}
