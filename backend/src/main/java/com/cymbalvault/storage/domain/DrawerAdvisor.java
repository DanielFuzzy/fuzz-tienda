package com.cymbalvault.storage.domain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Compares all compartments of all drawers for one cymbal. The result is only advice: it changes
 * nothing and says nothing about structural safety. The same drawers always give the same advice.
 */
public final class DrawerAdvisor {

  /** Which consideration cost how much. */
  public record Score(
      double zone,
      double sides,
      double column,
      double crowding,
      double drawers,
      double mirror,
      double access) {

    public double total() {
      return zone + sides + column + crowding + drawers + mirror + access;
    }
  }

  /**
   * A possible place. The loads after it include the cymbal, those before it do not, not even when
   * it already stands in the drawer.
   *
   * @param frontToBack the index from 0 at the front, among the other cymbals
   * @param current whether the cymbal stands in this compartment now
   */
  public record Option(
      UUID drawerId,
      int compartment,
      int frontToBack,
      boolean current,
      Load drawerBefore,
      Load drawerAfter,
      Load compartmentBefore,
      Load compartmentAfter,
      Score score,
      List<String> reasons) {}

  public record Rejection(UUID drawerId, int compartment, Obstacle obstacle) {}

  /** The best option comes first. */
  public record Advice(List<Option> options, List<Rejection> rejections, List<String> warnings) {}

  private record Spot(int index, int inFront, int hidden) {}

  /** Penalty by steps from the edge, from C1/C8 to C4/C5. Soft: a full zone loses to a free one. */
  private static final double[] LARGE = {0, 0.4, 0.8, 1};

  private static final double[] FAIRLY_LARGE = {0, 0.15, 0.6, 0.8};
  private static final double[] MEDIUM = {0.4, 0, 0, 0.3};
  private static final double[] SMALL = {0.9, 0.5, 0, 0};

  private final CymbalFacts cymbal;
  private final List<StorageDrawer> drawers;
  private final Map<UUID, CymbalFacts> facts;
  private final AdvisorWeights weights;

  private DrawerAdvisor(
      CymbalFacts cymbal,
      List<StorageDrawer> drawers,
      Map<UUID, CymbalFacts> facts,
      AdvisorWeights weights) {
    this.cymbal = cymbal;
    this.drawers = drawers;
    this.facts = facts;
    this.weights = weights;
  }

  public static Advice advise(
      CymbalFacts cymbal,
      List<StorageDrawer> drawers,
      Map<UUID, CymbalFacts> facts,
      AdvisorWeights weights) {
    return new DrawerAdvisor(cymbal, drawers, facts, weights).advise();
  }

  private Advice advise() {
    List<Option> options = new ArrayList<>();
    List<Rejection> rejections = new ArrayList<>();
    for (StorageDrawer drawer : drawers) {
      for (StorageCompartment compartment : drawer.compartments()) {
        Optional<Obstacle> obstacle =
            compartment.frontToBack().contains(cymbal.id())
                ? Optional.empty()
                : drawer.obstacleTo(cymbal, compartment.number(), facts);
        obstacle.ifPresentOrElse(
            found -> rejections.add(new Rejection(drawer.id(), compartment.number(), found)),
            () -> options.add(option(drawer, compartment)));
      }
    }
    // The sort is stable, so equal places stay in the order drawer 1 C1 to drawer 2 C8. Rounding
    // keeps the tiny errors of floating point from deciding.
    options.sort(Comparator.comparingLong(option -> Math.round(option.score().total() * 1e6)));
    return new Advice(options, rejections, warnings(options));
  }

  private Option option(StorageDrawer drawer, StorageCompartment compartment) {
    StorageCompartment others = compartment.without(cymbal.id());
    Spot spot = bestSpot(others);
    Load drawerBefore = drawer.loadWithout(cymbal.id(), facts);
    Load before = StorageDrawer.load(others, facts);
    Load after = before.plus(cymbal);
    double zone = zoneOf(cymbal.diameterInches())[compartment.stepsFromEdge()];
    Score score =
        new Score(
            weights.zone() * zone,
            weights.sides() * imbalance(drawer, compartment.isLeft()),
            weights.column() * amount(after) / Math.max(amount(after), heaviestColumn()),
            weights.crowding() * before.cymbals() / (before.cymbals() + 2.0),
            weights.drawers() * shareOfDrawer(drawer),
            weights.mirror() * mirrorImbalance(drawer, compartment, after),
            weights.access() * accessPenalty(spot, before.cymbals()));
    return new Option(
        drawer.id(),
        compartment.number(),
        spot.index(),
        compartment.frontToBack().contains(cymbal.id()),
        drawerBefore,
        drawerBefore.plus(cymbal),
        before,
        after,
        score,
        reasons(drawer, compartment, zone, spot, before));
  }

  /** Small cymbals in front of large ones, as long as few have to be moved to get there. */
  private Spot bestSpot(StorageCompartment others) {
    Spot best = null;
    for (int index = 0; index <= others.frontToBack().size(); index++) {
      int hidden = 0;
      for (int i = 0; i < others.frontToBack().size(); i++) {
        int difference =
            facts
                .get(others.frontToBack().get(i))
                .diameterInches()
                .compareTo(cymbal.diameterInches());
        // A larger one in front hides this cymbal, and this one hides smaller ones behind it.
        if (i < index ? difference > 0 : difference < 0) {
          hidden++;
        }
      }
      Spot spot = new Spot(index, index, hidden);
      if (best == null || cost(spot) < cost(best)) {
        best = spot;
      }
    }
    return best;
  }

  private static int cost(Spot spot) {
    return spot.inFront() + 3 * spot.hidden();
  }

  private static double accessPenalty(Spot spot, int others) {
    return others == 0 ? 0 : cost(spot) / (4.0 * others);
  }

  private static double[] zoneOf(BigDecimal inches) {
    double size = inches.doubleValue();
    return size >= 19 ? LARGE : size >= 17 ? FAIRLY_LARGE : size >= 15 ? MEDIUM : SMALL;
  }

  /**
   * Grams where all weights are known, otherwise the number of cymbals. A mixture would make the
   * places with unknown weights look light.
   */
  private double amount(Load load) {
    return weighable() ? load.bestGuessGrams() : load.cymbals();
  }

  private boolean weighable() {
    return cymbal.weightGrams() != null
        && drawers.stream()
            .allMatch(drawer -> drawer.loadWithout(cymbal.id(), facts).unknown() == 0);
  }

  private double heaviestColumn() {
    return drawers.stream()
        .flatMap(drawer -> drawer.compartments().stream())
        .mapToDouble(each -> amount(StorageDrawer.load(each.without(cymbal.id()), facts)))
        .max()
        .orElse(0);
  }

  private double sideWithout(StorageDrawer drawer, boolean left) {
    return drawer.compartments().stream()
        .filter(each -> each.isLeft() == left)
        .mapToDouble(each -> amount(StorageDrawer.load(each.without(cymbal.id()), facts)))
        .sum();
  }

  /** 0 when both sides are equal afterwards, 1 when everything is on one side. */
  private double imbalance(StorageDrawer drawer, boolean onTheLeft) {
    double own = amount(Load.NONE.plus(cymbal));
    double left = sideWithout(drawer, true) + (onTheLeft ? own : 0);
    double right = sideWithout(drawer, false) + (onTheLeft ? 0 : own);
    return Math.abs(left - right) / (left + right);
  }

  private double mirrorImbalance(
      StorageDrawer drawer, StorageCompartment compartment, Load compartmentAfter) {
    StorageCompartment opposite = drawer.compartment(compartment.mirror()).without(cymbal.id());
    double here = amount(compartmentAfter);
    double there = amount(StorageDrawer.load(opposite, facts));
    return Math.abs(here - there) / (here + there);
  }

  private double shareOfDrawer(StorageDrawer drawer) {
    double own = 0;
    double all = 0;
    for (StorageDrawer each : drawers) {
      Load load = each.loadWithout(cymbal.id(), facts);
      if (each == drawer) {
        load = load.plus(cymbal);
        own = amount(load) / each.settings().limitGrams();
      }
      all += amount(load) / each.settings().limitGrams();
    }
    return own / all;
  }

  private List<String> reasons(
      StorageDrawer drawer, StorageCompartment compartment, double zone, Spot spot, Load before) {
    List<String> reasons = new ArrayList<>();
    String size = cymbal.diameterInches().stripTrailingZeros().toPlainString();
    if (zone == 0) {
      reasons.add("This zone suits a cymbal of " + size + "″.");
    } else if (zone <= 0.5) {
      reasons.add("This zone is next to the usual one for " + size + "″.");
    } else {
      reasons.add("This is not the usual zone for " + size + "″.");
    }

    double left = sideWithout(drawer, true);
    double right = sideWithout(drawer, false);
    if (left != right) {
      reasons.add(
          compartment.isLeft() == left < right
              ? "It is on the lighter side of the drawer."
              : "It is on the heavier side of the drawer.");
    }
    if (before.cymbals() == 0) {
      reasons.add("The column is empty.");
    } else {
      reasons.add(
          before.cymbals() == 1
              ? "The column holds 1 cymbal."
              : "The column holds " + before.cymbals() + " cymbals.");
      reasons.add(
          switch (spot.inFront()) {
            case 0 -> "It goes in front, so nothing has to be moved.";
            case 1 -> "Move 1 cymbal aside first.";
            default -> "Move " + spot.inFront() + " cymbals aside first.";
          });
      if (spot.hidden() == 0) {
        reasons.add("Small cymbals stay in front of large ones.");
      }
    }
    for (StorageDrawer other : drawers) {
      if (other != drawer && usedShare(other) > usedShare(drawer)) {
        reasons.add("This drawer is used less than the other one.");
      }
    }
    return List.copyOf(reasons);
  }

  private double usedShare(StorageDrawer drawer) {
    return amount(drawer.loadWithout(cymbal.id(), facts)) / drawer.settings().limitGrams();
  }

  private List<String> warnings(List<Option> options) {
    List<String> warnings = new ArrayList<>();
    if (options.isEmpty()) {
      warnings.add("No column can take this cymbal within the limits you set.");
    }
    if (cymbal.weightGrams() == null) {
      warnings.add(
          "The weight of this cymbal is unknown, so no weight limit can be checked for it.");
    } else if (!cymbal.measured()) {
      warnings.add(
          "The weight of this cymbal is not measured, so no weight limit can be checked for it.");
    }
    Load all =
        drawers.stream()
            .map(drawer -> drawer.loadWithout(cymbal.id(), facts))
            .reduce(Load.NONE, Load::plus);
    int unmeasured = all.estimated() + all.unknown();
    if (unmeasured > 0) {
      warnings.add(
          "Cymbals in the drawers without a measured weight: "
              + unmeasured
              + ". The real load is higher than the measured one.");
    }
    if (!weighable()) {
      warnings.add("Because weights are missing, the balance is judged by the number of cymbals.");
    }
    for (StorageDrawer drawer : drawers) {
      if (!drawer.settings().limitVerified()) {
        warnings.add(
            "The limit of drawer " + drawer.number() + " is approximate and not verified.");
      }
    }
    if (drawers.stream()
        .flatMap(drawer -> drawer.compartments().stream())
        .anyMatch(each -> each.limits().maxWeightGrams() == null)) {
      warnings.add("Columns without a weight limit of their own are not checked for weight.");
    }
    return List.copyOf(warnings);
  }
}
