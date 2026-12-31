package com.cymbalvault.marketwatch.domain;

import java.util.Optional;

/**
 * The condition of an item, from best to worst. {@link #USED} says only that it was used, as eBay
 * does, so it can't be compared with a grade.
 */
public enum ItemCondition {
  NEW(0),
  OPEN_BOX(1),
  EXCELLENT(2),
  VERY_GOOD(3),
  GOOD(4),
  FAIR(5),
  FOR_PARTS(6),
  USED(-1);

  private final int rank;

  ItemCondition(int rank) {
    this.rank = rank;
  }

  /** Whether this is the given condition or better, if that can be known. */
  public Optional<Boolean> atLeast(ItemCondition least) {
    if (least == null) {
      return Optional.of(true);
    }
    if (least == USED) {
      return Optional.of(this != FOR_PARTS);
    }
    if (rank < 0) {
      return least == FOR_PARTS ? Optional.of(true) : Optional.empty();
    }
    return Optional.of(rank <= least.rank);
  }
}
