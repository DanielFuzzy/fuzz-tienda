package com.cymbalvault.studio.domain;

import com.cymbalvault.shared.domain.RuleViolationException;

/**
 * How far pictures in front of one background may differ from each other. All but the rotation are
 * shares of the picture or of the size.
 *
 * @param across how far the cymbal may move to each side
 * @param down how far it may move up or down
 * @param scale how much larger or smaller it may be. Small enough never to swap two sizes that are
 *     an inch apart
 * @param framing how much of the edges of the scene may be left out, together with the cymbal
 * @param rotation degrees to each side
 */
public record Variation(double across, double down, double scale, double framing, double rotation) {

  public static final Variation NONE = new Variation(0, 0, 0, 0, 0);
  public static final Variation USUAL = new Variation(0.01, 0.006, 0.008, 0.04, 0);

  public Variation {
    if (!(within(across, 0.05)
        && within(down, 0.05)
        && within(scale, 0.02)
        && within(framing, 0.1)
        && within(rotation, 3))) {
      throw new RuleViolationException(
          "variation_too_large", "These differences are too large to look natural");
    }
  }

  private static boolean within(double value, double most) {
    return value >= 0 && value <= most;
  }
}
