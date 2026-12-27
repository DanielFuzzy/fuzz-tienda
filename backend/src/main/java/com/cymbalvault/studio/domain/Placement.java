package com.cymbalvault.studio.domain;

import com.cymbalvault.shared.domain.RuleViolationException;

/**
 * Where a whole cymbal sits in front of a background, as shares of the square picture. For a pair,
 * the centre is that of both together and the size that of one cymbal.
 *
 * @param x centre, from the left
 * @param y centre, from the top
 * @param size diameter of the cymbal
 */
public record Placement(double x, double y, double size) {

  public static final Placement USUAL = new Placement(0.5, 0.5, 0.86);

  private static final double TOLERANCE = 1e-9;

  public Placement {
    double half = size / 2 - TOLERANCE;
    if (!(size >= 0.3 && x >= half && y >= half && x <= 1 - half && y <= 1 - half)) {
      throw new RuleViolationException(
          "placement_outside", "The whole cymbal has to fit into the picture");
    }
  }
}
