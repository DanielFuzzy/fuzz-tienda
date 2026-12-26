package com.cymbalvault.storage.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * How loaded a compartment is, for its colour. Without a limit it is only a comparison with the
 * other compartments of the drawer. It is never a statement about safety.
 */
public enum LoadLevel {
  EMPTY,
  /** There are cymbals, but nothing is known that a level could be based on. */
  UNKNOWN,
  LOW,
  MEDIUM,
  HIGH;

  public enum Basis {
    LIMIT,
    COMPARISON
  }

  /**
   * @param share the share of the limit that is used, or null without a limit
   */
  public record Assessment(LoadLevel level, Basis basis, Double share) {}

  public static List<Assessment> of(StorageDrawer drawer, Map<UUID, CymbalFacts> facts) {
    List<Load> loads =
        drawer.compartments().stream().map(each -> StorageDrawer.load(each, facts)).toList();
    double average =
        loads.stream().mapToInt(Load::measuredGrams).filter(grams -> grams > 0).average().orElse(0);
    List<Assessment> result = new ArrayList<>();
    for (int i = 0; i < loads.size(); i++) {
      result.add(assess(loads.get(i), drawer.compartments().get(i).limits(), average));
    }
    return result;
  }

  private static Assessment assess(Load load, CompartmentLimits limits, double average) {
    Double share = null;
    if (limits.maxWeightGrams() != null && (load.measuredGrams() > 0 || load.cymbals() == 0)) {
      share = load.measuredGrams() / (double) limits.maxWeightGrams();
    }
    if (limits.maxCymbals() != null) {
      double places = load.cymbals() / (double) limits.maxCymbals();
      share = share == null ? places : Math.max(share, places);
    }
    if (load.cymbals() == 0) {
      return new Assessment(EMPTY, share == null ? Basis.COMPARISON : Basis.LIMIT, share);
    }
    if (share != null) {
      return new Assessment(level(share, 0.6, 0.85), Basis.LIMIT, share);
    }
    if (load.measuredGrams() == 0) {
      return new Assessment(UNKNOWN, Basis.COMPARISON, null);
    }
    return new Assessment(level(load.measuredGrams() / average, 1.1, 1.5), Basis.COMPARISON, null);
  }

  /** The level of a whole drawer, by its measured load. */
  public static LoadLevel of(Load load, DrawerSettings settings) {
    if (load.cymbals() == 0) {
      return EMPTY;
    }
    return load.measuredGrams() == 0
        ? UNKNOWN
        : level(load.measuredGrams() / (double) settings.limitGrams(), 0.7, 0.9);
  }

  private static LoadLevel level(double value, double medium, double high) {
    return value > high ? HIGH : value > medium ? MEDIUM : LOW;
  }
}
