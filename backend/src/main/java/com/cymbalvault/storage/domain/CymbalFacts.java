package com.cymbalvault.storage.domain;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * What storage needs to know about a cymbal. The weight is null when it is unknown, and measured
 * only when the owner said that it was on a scale.
 */
public record CymbalFacts(
    UUID id, String type, BigDecimal diameterInches, Integer weightGrams, boolean measured) {

  public CymbalFacts {
    measured = measured && weightGrams != null;
  }

  /** With a weight of unknown origin. */
  public CymbalFacts(UUID id, String type, BigDecimal diameterInches, Integer weightGrams) {
    this(id, type, diameterInches, weightGrams, false);
  }
}
