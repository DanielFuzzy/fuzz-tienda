package com.cymbalvault.collection.domain;

import com.cymbalvault.collection.domain.WeightResearch.PublishedWeight;
import java.util.List;

/**
 * What a cymbal probably weighs, in grams. Always a range, because no two cymbals of a model are
 * alike. It is never a measurement and never stands in for one.
 *
 * @param marginPercent how far it may be off
 * @param contradictory whether the weights it is based on lie far apart
 * @param thickness what a calculation assumed, or null when it didn't know
 * @param evidence the weighed cymbals it is based on, the nearest in size first
 * @param sources the weights on the web it is based on
 */
public record WeightEstimate(
    Basis basis,
    int lowest,
    int likely,
    int highest,
    int marginPercent,
    Confidence confidence,
    boolean contradictory,
    Thickness thickness,
    List<WeighedCymbal> evidence,
    List<PublishedWeight> sources) {

  public enum Basis {
    /** Weighed by the owner. */
    SAME_MODEL,
    /** Stated on the web for this model and size. */
    PUBLISHED,
    /** The same line and type in another size, with the weight adjusted to the area. */
    SAME_LINE,
    /** From the material, the thickness and the size. */
    CALCULATED
  }

  public enum Confidence {
    GOOD,
    FAIR,
    LOW
  }
}
