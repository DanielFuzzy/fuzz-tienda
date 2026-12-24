package com.cymbalvault.collection.domain;

import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shared.domain.Text;

public record Defect(DefectType type, String description) {

  public Defect {
    if (type == null) {
      throw new RuleViolationException("defect_type_required", "Defect type is required");
    }
    description = Text.optional(description, "Defect description", 500);
  }
}
