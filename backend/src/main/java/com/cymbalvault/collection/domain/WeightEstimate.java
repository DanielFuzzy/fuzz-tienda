package com.cymbalvault.collection.domain;

import java.util.List;

/**
 * What a cymbal probably weighs, in grams. Always a range, because no two cymbals of a model are
 * alike. It is never a measurement and never stands in for one.
 *
 * @param contradictory whether the weights it is based on lie far apart
 * @param evidence the weighed cymbals it is based on, the nearest in size first
 */
public record WeightEstimate(
    Basis basis,
    int lowest,
    int likely,
    int highest,
    Confidence confidence,
    boolean contradictory,
    List<WeighedCymbal> evidence) {

  public enum Basis {
    SAME_MODEL,
    /** The same line and type in another size, with the weight adjusted to the area. */
    SAME_LINE,
    /** The same type in nearly the same size, of any maker. */
    SAME_TYPE
  }

  public enum Confidence {
    GOOD,
    FAIR,
    LOW
  }
}
