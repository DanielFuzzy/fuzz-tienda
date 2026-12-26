package com.cymbalvault.storage.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Finds places for several cymbals at once. The best place of one depends on where the others go,
 * so all of them are judged together: the total of what {@link DrawerAdvisor} makes of every place
 * is brought down until no move and no exchange lowers it any further. For a single cymbal that is
 * exactly the advice of the advisor. The same situation always gives the same plan, and no cymbal
 * that already stands in a drawer is ever moved.
 */
final class BatchPlanner {

  /**
   * @param kept a place that has to stay as it is as long as the limits allow it, or null
   */
  record Candidate(CymbalFacts cymbal, PlannedPlace kept) {}

  private record Column(StorageDrawer drawer, int number) {}

  private record Attempt(Map<UUID, Column> columns, Projection result, double cost) {}

  /** Dearer than any set of places, so that a place for everybody always comes first. */
  private static final double WITHOUT_PLACE = 1e6;

  private static final double NOTICEABLE = 1e-6;

  /** Enough for every batch the app accepts. It keeps an unlucky one from taking forever. */
  private static final int MAX_ATTEMPTS = 6000;

  private final AdvisorWeights weights;
  private final Projection base;
  private final List<CymbalFacts> free = new ArrayList<>();
  private final List<Column> columns = new ArrayList<>();
  private int attempts;

  private BatchPlanner(
      List<Candidate> batch,
      List<StorageDrawer> drawers,
      Map<UUID, CymbalFacts> facts,
      AdvisorWeights weights) {
    this.weights = weights;
    this.base = new Projection(drawers, facts);
    for (Candidate each : batch) {
      if (each.kept() == null || base.put(each.cymbal(), each.kept()).isPresent()) {
        free.add(each.cymbal());
      }
    }
    // The large and heavy ones have the fewest good places. The sort is stable, so equal ones stay
    // in the order of the batch.
    free.sort(
        Comparator.comparing(CymbalFacts::diameterInches)
            .thenComparing(
                CymbalFacts::weightGrams, Comparator.nullsFirst(Comparator.naturalOrder()))
            .reversed());
    for (StorageDrawer drawer : drawers) {
      for (StorageCompartment compartment : drawer.compartments()) {
        columns.add(new Column(drawer, compartment.number()));
      }
    }
  }

  /** The drawers with everybody in place. Who fits nowhere within the limits is missing. */
  static Projection plan(
      List<Candidate> batch,
      List<StorageDrawer> drawers,
      Map<UUID, CymbalFacts> facts,
      AdvisorWeights weights) {
    return new BatchPlanner(batch, drawers, facts, weights).plan();
  }

  private Projection plan() {
    Attempt best = attempt(Map.of());
    for (CymbalFacts cymbal : free) {
      best = withBestColumnFor(cymbal, best);
    }
    boolean better = true;
    while (better && attempts < MAX_ATTEMPTS) {
      Attempt before = best;
      for (CymbalFacts cymbal : free) {
        best = withBestColumnFor(cymbal, best);
      }
      best = withExchanges(best);
      better = best != before;
    }
    return best.result();
  }

  private Attempt withBestColumnFor(CymbalFacts cymbal, Attempt soFar) {
    Attempt best = soFar;
    for (Column column : columns) {
      if (!column.equals(soFar.columns().get(cymbal.id()))) {
        best = cheaper(best, with(soFar.columns(), cymbal, column));
      }
    }
    return best;
  }

  /** Two cymbals change places, or one makes room for another that has none and moves on. */
  private Attempt withExchanges(Attempt soFar) {
    Attempt best = soFar;
    for (CymbalFacts one : free) {
      for (CymbalFacts other : free) {
        Column left = best.columns().get(one.id());
        Column taken = best.columns().get(other.id());
        if (taken == null || taken.equals(left)) {
          continue;
        }
        if (left == null) {
          for (Column next : columns) {
            best = cheaper(best, with(with(best.columns(), one, taken), other, next));
          }
        } else if (free.indexOf(one) < free.indexOf(other)) {
          best = cheaper(best, with(with(best.columns(), one, taken), other, left));
        }
      }
    }
    return best;
  }

  private static Map<UUID, Column> with(
      Map<UUID, Column> columns, CymbalFacts cymbal, Column column) {
    Map<UUID, Column> changed = new HashMap<>(columns);
    changed.put(cymbal.id(), column);
    return changed;
  }

  private Attempt cheaper(Attempt best, Map<UUID, Column> columns) {
    if (attempts >= MAX_ATTEMPTS) {
      return best;
    }
    Attempt next = attempt(columns);
    return next.cost() < best.cost() - NOTICEABLE ? next : best;
  }

  /** Always filled in the same order, so that the result does not depend on the way to it. */
  private Attempt attempt(Map<UUID, Column> wanted) {
    attempts++;
    Projection result = base.copy();
    Map<UUID, Column> found = new HashMap<>();
    double cost = 0;
    for (CymbalFacts cymbal : free) {
      Column column = wanted.get(cymbal.id());
      if (column != null
          && result.put(cymbal, result.drawer(column.drawer().id()), column.number()).isEmpty()) {
        found.put(cymbal.id(), column);
      } else {
        cost += WITHOUT_PLACE;
      }
    }
    for (CymbalFacts cymbal : free) {
      Column column = found.get(cymbal.id());
      if (column != null) {
        cost += result.cost(cymbal, result.drawer(column.drawer().id()), column.number(), weights);
      }
    }
    return new Attempt(found, result, cost);
  }
}
