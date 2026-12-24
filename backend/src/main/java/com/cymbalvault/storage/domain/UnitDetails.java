package com.cymbalvault.storage.domain;

import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shared.domain.Text;

/** The editable description of a storage unit. A null weight limit means there is none. */
public record UnitDetails(String name, UnitKind kind, Integer maxWeightGrams, String notes) {

  public UnitDetails {
    name = Text.required(name, "Unit name", 120);
    if (kind == null) {
      throw new RuleViolationException("unit_kind_required", "The kind of unit is required");
    }
    if (maxWeightGrams != null && maxWeightGrams < 1) {
      throw new RuleViolationException("weight_limit_invalid", "The weight limit must be positive");
    }
    notes = Text.optional(notes, "Notes", 2000);
  }
}
