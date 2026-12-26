package com.cymbalvault.storage.domain;

import com.cymbalvault.storage.domain.PlacementPlan.Situation;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** What a plan would lead to, and why it looks the way it does. */
public record Outlook(
    List<Prospect> cymbals,
    List<StorageDrawer> drawers,
    Map<UUID, CymbalFacts> facts,
    List<String> warnings) {

  /**
   * One cymbal that waits for its place.
   *
   * @param frontToBack the index once everybody stands in the column, or null without a place
   * @param companions how many others stand in the column then
   */
  public record Prospect(
      PlannedCymbal cymbal,
      CymbalFacts facts,
      Integer frontToBack,
      int companions,
      List<String> reasons,
      List<String> warnings,
      List<Alternative> alternatives) {}

  public record Alternative(UUID drawerId, int compartment) {}

  private static final int MAX_REASONS = 3;
  private static final int MAX_ALTERNATIVES = 2;

  /** An alternative that costs more than this is no real choice. */
  private static final double COMPARABLE = 1.5;

  static Outlook of(PlacementPlan plan, Situation situation) {
    Projection planned = plan.project(situation, _ -> true);
    List<Prospect> prospects =
        plan.waiting().stream().map(each -> prospect(each, planned, situation)).toList();
    return new Outlook(
        prospects, planned.drawers(), planned.facts(), warnings(prospects, planned, situation));
  }

  private static Prospect prospect(PlannedCymbal cymbal, Projection planned, Situation situation) {
    CymbalFacts facts = PlacementPlan.factsOf(cymbal, situation);
    PlannedPlace place = planned.placeOf(cymbal.standsAs());
    List<String> warnings = new ArrayList<>();
    if (facts.weightGrams() == null) {
      warnings.add(
          "Its weight is unknown. The place follows from its size and from the number of cymbals, "
              + "and no weight limit can be checked for it.");
    } else if (!facts.measured()) {
      warnings.add("Its weight is an estimate, so no weight limit can be checked for it.");
    }
    if (place == null) {
      warnings.addFirst(
          cymbal.place() == null
              ? "No column can take this cymbal within the limits you set."
              : "This place is no longer possible within the limits you set. Calculate again.");
      return new Prospect(cymbal, facts, null, 0, List.of(), warnings, List.of());
    }
    StorageDrawer drawer = planned.drawer(place.drawerId());
    StorageCompartment column = drawer.compartment(place.compartment());
    return new Prospect(
        cymbal,
        facts,
        place.inFront().size(),
        column.frontToBack().size() - 1,
        reasons(cymbal, facts, drawer, column, planned),
        List.copyOf(warnings),
        alternatives(cymbal, facts, place, planned, situation));
  }

  private static List<String> reasons(
      PlannedCymbal cymbal,
      CymbalFacts facts,
      StorageDrawer drawer,
      StorageCompartment column,
      Projection planned) {
    List<String> reasons = new ArrayList<>();
    if (cymbal.chosenByOwner()) {
      reasons.add("You chose this place.");
    }
    String size = facts.diameterInches().stripTrailingZeros().toPlainString();
    boolean usual = DrawerAdvisor.isUsualZone(facts, column);
    if (usual && column.stepsFromEdge() == 0) {
      reasons.add("An outer column, because it measures " + size + "″.");
    } else if (usual && column.stepsFromEdge() == 3) {
      reasons.add("A column in the middle, because it measures " + size + "″.");
    } else if (usual) {
      reasons.add("This zone suits a cymbal of " + size + "″.");
    } else if (cymbal.chosenByOwner()) {
      reasons.add("This is not the usual zone for " + size + "″.");
    } else {
      reasons.add(
          "The usual columns for " + size + "″ are fuller or heavier now, or can't take it.");
    }

    int here = column.frontToBack().size();
    int inOtherColumns =
        planned.drawers().stream()
            .flatMap(each -> each.compartments().stream())
            .filter(each -> !each.id().equals(column.id()))
            .filter(each -> DrawerAdvisor.isUsualZone(facts, each))
            .mapToInt(each -> each.frontToBack().size())
            .min()
            .orElse(0);
    if (here == 1) {
      reasons.add("It has the column to itself.");
    } else if (usual && inOtherColumns >= here) {
      reasons.add("No other column for this size holds fewer cymbals.");
    }
    int index = column.frontToBack().indexOf(facts.id());
    if (here > 1 && hidesNothing(column, index, planned.facts())) {
      reasons.add(
          index == 0
              ? "It goes in front, where it is easy to reach."
              : "Smaller cymbals stay in front of it, where they are easy to reach.");
    }
    if (evensOut(drawer, planned.facts())) {
      reasons.add("It keeps the left and right side of the drawer even.");
    }
    return List.copyOf(reasons.subList(0, Math.min(MAX_REASONS, reasons.size())));
  }

  /** No larger one in front of a smaller one, seen from this cymbal. */
  private static boolean hidesNothing(
      StorageCompartment column, int index, Map<UUID, CymbalFacts> facts) {
    List<UUID> all = column.frontToBack();
    var own = facts.get(all.get(index)).diameterInches();
    for (int i = 0; i < all.size(); i++) {
      int difference = facts.get(all.get(i)).diameterInches().compareTo(own);
      if (i < index ? difference > 0 : difference < 0) {
        return false;
      }
    }
    return true;
  }

  private static boolean evensOut(StorageDrawer drawer, Map<UUID, CymbalFacts> facts) {
    return drawer.cymbals().size() > 1
        && SideBalance.of(drawer, facts).state() == SideBalance.State.BALANCED;
  }

  private static List<Alternative> alternatives(
      PlannedCymbal cymbal,
      CymbalFacts facts,
      PlannedPlace place,
      Projection planned,
      Situation situation) {
    var options =
        DrawerAdvisor.advise(facts, planned.drawers(), planned.facts(), situation.weights())
            .options();
    Optional<Double> now =
        options.stream()
            .filter(DrawerAdvisor.Option::current)
            .map(each -> each.score().total())
            .findFirst();
    return options.stream()
        .filter(each -> !each.current())
        .filter(each -> each.score().total() - now.orElse(0.0) < COMPARABLE)
        .limit(MAX_ALTERNATIVES)
        .map(each -> new Alternative(each.drawerId(), each.compartment()))
        .toList();
  }

  private static List<String> warnings(
      List<Prospect> prospects, Projection planned, Situation situation) {
    List<String> warnings = new ArrayList<>();
    long unknown = prospects.stream().filter(each -> each.facts().weightGrams() == null).count();
    if (unknown > 0) {
      warnings.add(
          "New cymbals of unknown weight: "
              + unknown
              + ". They are not counted as zero, so the real load will be higher than shown.");
    }
    Load all =
        planned.drawers().stream()
            .map(each -> each.load(planned.facts()))
            .reduce(Load.NONE, Load::plus);
    if (all.unknown() > 0) {
      warnings.add("Because weights are missing, the balance is judged by the number of cymbals.");
    }
    for (StorageDrawer drawer : planned.drawers()) {
      Load load = drawer.load(planned.facts());
      if (load.bestGuessGrams() > drawer.settings().limitGrams()) {
        warnings.add(
            "With the estimated weights, drawer " + drawer.number() + " would be above its limit.");
      }
    }
    for (StorageDrawer drawer : situation.drawers()) {
      if (!drawer.settings().limitVerified()) {
        warnings.add(
            "The limit of drawer " + drawer.number() + " is approximate and not verified.");
      }
    }
    return List.copyOf(warnings);
  }
}
