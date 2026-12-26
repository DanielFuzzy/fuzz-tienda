package com.cymbalvault.storage.domain;

/**
 * How much each consideration counts when a place in the drawers is chosen. Every consideration
 * gives a penalty from 0 to 1, which is multiplied by its weight. The lowest total wins.
 *
 * @param zone large cymbals outside, small ones in the middle
 * @param sides equal load on the left and right of a drawer
 * @param column avoiding the columns that are heavy already
 * @param crowding avoiding the columns that hold many cymbals already
 * @param drawers equal use of both drawers, measured against their limits
 * @param mirror equal load at the same distance from both ends
 * @param access easy access, with small cymbals in front of large ones
 */
public record AdvisorWeights(
    double zone,
    double sides,
    double column,
    double crowding,
    double drawers,
    double mirror,
    double access) {

  public static final AdvisorWeights DEFAULT = new AdvisorWeights(4, 2, 2, 3, 2, 1, 1);

  public AdvisorWeights {
    if (Math.min(
            Math.min(Math.min(zone, sides), Math.min(column, crowding)),
            Math.min(Math.min(drawers, mirror), access))
        < 0) {
      throw new IllegalArgumentException("The weights of the advisor cannot be negative");
    }
  }
}
