package com.cymbalvault.gifts.domain;

import com.cymbalvault.shared.domain.RuleViolationException;

/**
 * Where a gift lies in the display cases that visitors see. These are set up in the browser and
 * have nothing to do with the places where the owner keeps cymbals.
 *
 * @param x from the left side of the column, 0, to the right one, 1
 * @param size 1 is the usual one
 * @param angle in degrees
 */
public record Placement(int displayCase, int column, double x, double size, double angle) {

  public static final int CASES = 2;
  public static final int COLUMNS = 8;

  public Placement {
    if (displayCase < 1
        || displayCase > CASES
        || column < 1
        || column > COLUMNS
        || !(x >= 0 && x <= 1)
        || !(size >= 0.5 && size <= 2)
        || !(angle >= -180 && angle <= 180)) {
      throw new RuleViolationException("gift_place_invalid", "This place is not in the cases");
    }
  }
}
