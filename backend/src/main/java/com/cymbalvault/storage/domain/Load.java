package com.cymbalvault.storage.domain;

import java.util.Collection;

/**
 * What a group of cymbals weighs, as far as it is known. Measured and estimated weights are never
 * added up silently, and an unknown weight is counted instead of being taken for zero.
 */
public record Load(
    int measuredGrams, int estimatedGrams, int measured, int estimated, int unknown) {

  public static final Load NONE = new Load(0, 0, 0, 0, 0);

  public static Load of(Collection<CymbalFacts> cymbals) {
    Load load = NONE;
    for (CymbalFacts cymbal : cymbals) {
      load = load.plus(cymbal);
    }
    return load;
  }

  public Load plus(CymbalFacts cymbal) {
    if (cymbal.weightGrams() == null) {
      return new Load(measuredGrams, estimatedGrams, measured, estimated, unknown + 1);
    }
    return cymbal.measured()
        ? new Load(
            measuredGrams + cymbal.weightGrams(), estimatedGrams, measured + 1, estimated, unknown)
        : new Load(
            measuredGrams, estimatedGrams + cymbal.weightGrams(), measured, estimated + 1, unknown);
  }

  public Load plus(Load other) {
    return new Load(
        measuredGrams + other.measuredGrams,
        estimatedGrams + other.estimatedGrams,
        measured + other.measured,
        estimated + other.estimated,
        unknown + other.unknown);
  }

  public int cymbals() {
    return measured + estimated + unknown;
  }

  /** Good enough to spread cymbals evenly, but not to check a limit. */
  public int bestGuessGrams() {
    return measuredGrams + estimatedGrams;
  }
}
