package com.cymbalvault.storage.domain;

import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shared.domain.Text;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.Set;

/**
 * What fits in a stack, as measured by the owner. A null diameter means any, and no allowed types
 * means all of them.
 */
public record StackSettings(
    String name,
    int maxCymbals,
    BigDecimal maxDiameterInches,
    Set<String> allowedTypes,
    String notes) {

  public StackSettings {
    name = Text.required(name, "Stack name", 120);
    if (maxCymbals < 1 || maxCymbals > 100) {
      throw new RuleViolationException(
          "stack_capacity_invalid", "A stack holds between 1 and 100 cymbals");
    }
    if (maxDiameterInches != null && maxDiameterInches.signum() <= 0) {
      throw new RuleViolationException(
          "stack_diameter_invalid", "The largest diameter must be positive");
    }
    allowedTypes = allowedTypes == null ? Set.of() : Set.copyOf(allowedTypes);
    notes = Text.optional(notes, "Notes", 2000);
  }

  /** Why this cymbal can never go here, however empty the stack is. */
  Optional<Obstacle> obstacleTo(CymbalFacts cymbal) {
    if (maxDiameterInches != null && cymbal.diameterInches().compareTo(maxDiameterInches) > 0) {
      return Optional.of(
          new Obstacle(
              "cymbal_too_large",
              "It is wider than the "
                  + maxDiameterInches.stripTrailingZeros().toPlainString()
                  + "″ that fit here"));
    }
    if (!allowedTypes.isEmpty() && !allowedTypes.contains(cymbal.type())) {
      return Optional.of(
          new Obstacle("cymbal_type_not_allowed", "This stack is reserved for other cymbal types"));
    }
    return Optional.empty();
  }
}
