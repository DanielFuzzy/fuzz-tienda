package com.cymbalvault.storage.domain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Suggests where a cymbal could go. It weighs, in this order of importance: keeping larger cymbals
 * below smaller ones, how many cymbals have to be lifted, and how closely the stack matches the
 * diameter. A suggestion changes nothing; only a confirmed move does.
 */
public final class PlacementAdvisor {

  private static final double PER_CYMBAL_OUT_OF_ORDER = 10;
  private static final double PER_CYMBAL_LIFTED = 3;

  /** Assumed waste, in inches, of a stack whose diameter nobody has measured. */
  private static final double UNMEASURED_WASTE = 2;

  /** The position counts from 0 at the bottom, among the other cymbals of the stack. */
  public record Suggestion(
      UUID unitId, UUID stackId, int position, List<String> reasons, double cost) {}

  public record Rejection(UUID unitId, UUID stackId, Obstacle obstacle) {}

  /** Suggestions are sorted from best to worst. */
  public record Advice(List<Suggestion> suggestions, List<Rejection> rejections) {}

  private PlacementAdvisor() {}

  /** The facts must cover every stored cymbal. */
  public static Advice advise(
      CymbalFacts cymbal, List<StorageUnit> units, Map<UUID, CymbalFacts> facts) {
    List<Suggestion> suggestions = new ArrayList<>();
    List<Rejection> rejections = new ArrayList<>();
    for (StorageUnit unit : units) {
      for (Stack stack : unit.stacks()) {
        unit.obstacleTo(cymbal, stack.id(), facts)
            .ifPresentOrElse(
                obstacle -> rejections.add(new Rejection(unit.id(), stack.id(), obstacle)),
                () -> suggestions.addAll(suggest(cymbal, unit, stack, facts)));
      }
    }
    suggestions.sort(Comparator.comparingDouble(Suggestion::cost));
    return new Advice(List.copyOf(suggestions), List.copyOf(rejections));
  }

  /** The best position in the stack, and the top as an easier alternative when it differs. */
  private static List<Suggestion> suggest(
      CymbalFacts cymbal, StorageUnit unit, Stack stack, Map<UUID, CymbalFacts> facts) {
    List<UUID> others = stack.cymbals().stream().filter(id -> !id.equals(cymbal.id())).toList();
    List<Suggestion> all = new ArrayList<>();
    for (int position = 0; position <= others.size(); position++) {
      all.add(evaluate(cymbal, unit, stack, others, position, facts));
    }
    Suggestion top = all.getLast();
    Suggestion best = all.stream().min(Comparator.comparingDouble(Suggestion::cost)).orElse(top);
    int current = stack.cymbals().indexOf(cymbal.id());
    return new TreeSet<>(List.of(best.position(), top.position()))
        .stream().filter(position -> position != current).map(all::get).toList();
  }

  private static Suggestion evaluate(
      CymbalFacts cymbal,
      StorageUnit unit,
      Stack stack,
      List<UUID> others,
      int position,
      Map<UUID, CymbalFacts> facts) {
    int smallerBelow = 0;
    int largerAbove = 0;
    for (int i = 0; i < others.size(); i++) {
      CymbalFacts other = facts.get(others.get(i));
      int difference =
          other == null ? 0 : other.diameterInches().compareTo(cymbal.diameterInches());
      if (i < position && difference < 0) {
        smallerBelow++;
      } else if (i >= position && difference > 0) {
        largerAbove++;
      }
    }
    int lifted = others.size() - position;
    BigDecimal largest = stack.settings().maxDiameterInches();
    double waste =
        largest == null
            ? UNMEASURED_WASTE
            : largest.subtract(cymbal.diameterInches()).doubleValue();
    double cost =
        PER_CYMBAL_OUT_OF_ORDER * (smallerBelow + largerAbove) + PER_CYMBAL_LIFTED * lifted + waste;

    List<String> reasons = new ArrayList<>();
    if (others.isEmpty()) {
      reasons.add("The stack is empty.");
    } else {
      if (smallerBelow + largerAbove == 0) {
        reasons.add("Larger cymbals stay below smaller ones.");
      }
      if (smallerBelow > 0) {
        reasons.add("It would lie on " + count(smallerBelow, "smaller cymbal") + ".");
      }
      if (largerAbove > 0) {
        reasons.add(count(largerAbove, "larger cymbal") + " would lie on it.");
      }
      reasons.add(
          lifted == 0 ? "Nothing needs lifting." : "Lift " + count(lifted, "cymbal") + " first.");
    }
    int free = stack.settings().maxCymbals() - others.size() - 1;
    reasons.add(
        free == 0 ? "The stack is then full." : "Room for " + free + " more after this one.");
    if (largest == null) {
      reasons.add("Nobody has recorded the largest diameter that fits, so check it.");
    }
    if (unit.details().maxWeightGrams() != null && cymbal.weightGrams() == null) {
      reasons.add("Its weight is unknown, so the weight limit could not be checked.");
    }
    return new Suggestion(unit.id(), stack.id(), position, List.copyOf(reasons), cost);
  }

  private static String count(int number, String noun) {
    return number + " " + noun + (number == 1 ? "" : "s");
  }
}
