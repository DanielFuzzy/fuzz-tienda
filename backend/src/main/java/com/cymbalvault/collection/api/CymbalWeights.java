package com.cymbalvault.collection.api;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Estimates what a cymbal weighs, also before it is registered. */
public interface CymbalWeights {

  /**
   * @param alloy null when it isn't known
   */
  record Cymbal(
      String manufacturer,
      String productLine,
      String name,
      String type,
      BigDecimal diameterInches,
      String alloy) {}

  /** Stated somewhere on the web for exactly this model and size. */
  record PublishedWeight(int grams, String url) {}

  /** What a search found. Thickness and alloy are null when nothing states them. */
  record Research(List<PublishedWeight> weights, String thickness, String alloy) {

    public static final Research NOTHING = new Research(List.of(), null, null);
  }

  record OwnCymbal(UUID id, String name, BigDecimal diameterInches, int grams) {}

  /**
   * @param marginPercent how far it may be off
   * @param own the weighed cymbals it is based on
   * @param sources the published weights it is based on
   */
  record Estimate(
      String basis,
      int lowest,
      int likely,
      int highest,
      int marginPercent,
      String confidence,
      boolean contradictory,
      String thickness,
      List<OwnCymbal> own,
      List<PublishedWeight> sources) {

    /** Whether the owner weighed enough of this model, so that a search adds nothing. */
    public boolean settled() {
      return basis.equals("SAME_MODEL") && !contradictory;
    }
  }

  /** Empty when nothing says enough about it. */
  Optional<Estimate> estimate(Cymbal cymbal, Research research);
}
