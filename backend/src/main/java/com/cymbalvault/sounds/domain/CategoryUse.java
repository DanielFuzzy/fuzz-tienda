package com.cymbalvault.sounds.domain;

import com.cymbalvault.shared.domain.RuleViolationException;

/**
 * What a category means for one type of cymbal.
 *
 * @param required whether a profile is complete only with it
 * @param position the order on the pages
 * @param x where the stick strikes, as a share of the cymbal, or null when nothing strikes it
 * @param y the same from the top
 */
public record CategoryUse(
    Category category, boolean required, int position, boolean active, Double x, Double y) {

  public CategoryUse {
    if ((x == null) != (y == null) || outside(x) || outside(y)) {
      throw new RuleViolationException(
          "strike_point_invalid", "The strike point must be on the cymbal");
    }
  }

  private static boolean outside(Double share) {
    return share != null && !(share >= 0 && share <= 1);
  }
}
