package com.cymbalvault.sounds.domain;

import com.cymbalvault.shared.domain.RuleViolationException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Where the stick strikes, as shares of the cymbal from the left and from the top. */
public record StrikePoint(double x, double y) {

  /** Closer than this, the names of two points cover each other on a phone. */
  private static final double APART = 0.15;

  private static final double STEP = Math.toRadians(30);
  private static final int STEPS = 12;
  private static final double SMALLEST_CIRCLE = 0.3;

  public StrikePoint {
    if (!(x >= 0 && x <= 1 && y >= 0 && y <= 1)) {
      throw new RuleViolationException(
          "strike_point_invalid", "The strike point must be on the cymbal");
    }
  }

  /**
   * The points of one cymbal by category. What the owner has placed stays exactly there. The usual
   * points of the type make room, so that none hides another.
   */
  public static Map<UUID, StrikePoint> of(List<CategoryUse> uses, Map<UUID, StrikePoint> placed) {
    List<StrikePoint> taken = new ArrayList<>();
    uses.stream()
        .map(use -> placed.get(use.category().id()))
        .forEach(own -> {
          if (own != null) {
            taken.add(own);
          }
        });
    Map<UUID, StrikePoint> found = new LinkedHashMap<>();
    for (CategoryUse use : uses) {
      if (use.x() == null) {
        continue;
      }
      UUID category = use.category().id();
      StrikePoint point = placed.get(category);
      if (point == null) {
        point = new StrikePoint(use.x(), use.y()).besides(taken);
        taken.add(point);
      }
      found.put(category, point);
    }
    return found;
  }

  /** The nearest free place around the middle of the cymbal. */
  private StrikePoint besides(List<StrikePoint> taken) {
    if (free(taken)) {
      return this;
    }
    double radius = Math.max(SMALLEST_CIRCLE, Math.hypot(x - 0.5, y - 0.5));
    double angle = Math.atan2(y - 0.5, x - 0.5);
    for (int i = 0; i < STEPS; i++) {
      double turned = angle + (i % 2 == 0 ? -1 : 1) * STEP * (i / 2 + 1);
      StrikePoint other =
          new StrikePoint(
              Math.clamp(0.5 + radius * Math.cos(turned), 0, 1),
              Math.clamp(0.5 + radius * Math.sin(turned), 0, 1));
      if (other.free(taken)) {
        return other;
      }
    }
    return this;
  }

  private boolean free(List<StrikePoint> taken) {
    return taken.stream().noneMatch(each -> Math.hypot(each.x - x, each.y - y) < APART);
  }
}
