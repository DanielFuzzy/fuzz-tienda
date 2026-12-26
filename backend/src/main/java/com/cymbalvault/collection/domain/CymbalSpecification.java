package com.cymbalvault.collection.domain;

import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shared.domain.Text;

/** What was measured or read on one physical cymbal. Every value is optional. */
public record CymbalSpecification(
    Integer weightGrams,
    WeightSource weightSource,
    Integer productionYear,
    String finish,
    String markings) {

  private static final int FIRST_PLAUSIBLE_YEAR = 1600;

  public CymbalSpecification {
    if (weightGrams != null && (weightGrams < 1 || weightGrams > 100_000)) {
      throw new RuleViolationException(
          "weight_out_of_range", "Weight must be between 1 and 100000 grams");
    }
    if (weightGrams == null) {
      weightSource = null;
    }
    if (productionYear != null
        && (productionYear < FIRST_PLAUSIBLE_YEAR || productionYear > 9999)) {
      throw new RuleViolationException(
          "production_year_out_of_range", "Production year must be 1600 or later");
    }
    finish = Text.optional(finish, "Finish", 80);
    markings = Text.optional(markings, "Markings", 500);
  }

  public static CymbalSpecification unknown() {
    return new CymbalSpecification(null, null, null, null, null);
  }

  CymbalSpecification withWeight(Integer grams, WeightSource source) {
    return new CymbalSpecification(grams, source, productionYear, finish, markings);
  }
}
