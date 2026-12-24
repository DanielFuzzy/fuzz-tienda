package com.cymbalvault.collection.domain;

import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shared.domain.Text;
import java.util.UUID;

/**
 * Reusable catalog information, such as "Paiste 2002 18-inch Crash". It never represents a cymbal
 * the owner holds: that is a {@link CymbalAsset}.
 */
public record CymbalModel(
    UUID id,
    UUID manufacturerId,
    String productLine,
    String name,
    CymbalType type,
    Diameter diameter,
    String alloy) {

  public CymbalModel {
    if (manufacturerId == null) {
      throw new RuleViolationException("manufacturer_required", "Manufacturer is required");
    }
    if (type == null) {
      throw new RuleViolationException("type_required", "Cymbal type is required");
    }
    if (diameter == null) {
      throw new RuleViolationException("diameter_required", "Diameter is required");
    }
    productLine = Text.required(productLine, "Product line", 120);
    name = Text.required(name, "Model name", 120);
    alloy = Text.optional(alloy, "Alloy", 80);
  }
}
