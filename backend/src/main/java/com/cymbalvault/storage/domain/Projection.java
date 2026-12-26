package com.cymbalvault.storage.domain;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The drawers as they would look with more cymbals in them. It works on copies, so that nothing in
 * it can be taken for a confirmed place.
 */
final class Projection {

  private final List<StorageDrawer> drawers;
  private final Map<UUID, CymbalFacts> facts;

  /** Shared by all copies, because a compartment never changes: a fuller one is another one. */
  private final IdentityHashMap<StorageCompartment, Load> loads;

  Projection(List<StorageDrawer> real, Map<UUID, CymbalFacts> facts) {
    this(real, facts, new IdentityHashMap<>());
  }

  private Projection(
      List<StorageDrawer> real,
      Map<UUID, CymbalFacts> facts,
      IdentityHashMap<StorageCompartment, Load> loads) {
    this.loads = loads;
    this.drawers = real.stream().map(StorageDrawer::copy).toList();
    this.facts = new HashMap<>(facts);
  }

  Projection copy() {
    return new Projection(drawers, facts, loads);
  }

  /** Puts a cymbal behind those that belong in front of it, unless a limit is in the way. */
  Optional<Obstacle> put(CymbalFacts cymbal, PlannedPlace place) {
    StorageDrawer drawer = drawer(place.drawerId());
    return put(
        cymbal,
        drawer,
        place.compartment(),
        place.indexIn(drawer.compartment(place.compartment())));
  }

  /** Puts a cymbal at the best position of a compartment, unless a limit is in the way. */
  Optional<Obstacle> put(CymbalFacts cymbal, StorageDrawer drawer, int compartment) {
    return put(
        cymbal,
        drawer,
        compartment,
        DrawerAdvisor.bestIndex(cymbal, drawer.compartment(compartment), facts));
  }

  Optional<Obstacle> put(CymbalFacts cymbal, StorageDrawer drawer, int compartment, int index) {
    Optional<Obstacle> obstacle = drawer.obstacleTo(cymbal, compartment, this::load);
    if (obstacle.isEmpty()) {
      drawer.imagine(cymbal.id(), compartment, index);
      facts.put(cymbal.id(), cymbal);
    }
    return obstacle;
  }

  private Load load(StorageCompartment compartment) {
    return loads.computeIfAbsent(compartment, each -> StorageDrawer.load(each, facts));
  }

  /** What the place of a cymbal costs, by the measure of the advisor. */
  double cost(CymbalFacts cymbal, StorageDrawer drawer, int compartment, AdvisorWeights weights) {
    return DrawerAdvisor.cost(cymbal, drawer, compartment, drawers, facts, weights, loads);
  }

  /** Null when it stands nowhere. */
  PlannedPlace placeOf(UUID cymbalId) {
    for (StorageDrawer drawer : drawers) {
      Optional<StorageCompartment> compartment = drawer.compartmentOf(cymbalId);
      if (compartment.isPresent()) {
        List<UUID> all = compartment.get().frontToBack();
        return new PlannedPlace(
            drawer.id(), compartment.get().number(), all.subList(0, all.indexOf(cymbalId)));
      }
    }
    return null;
  }

  StorageDrawer drawer(UUID id) {
    return drawers.stream().filter(each -> each.id().equals(id)).findFirst().orElseThrow();
  }

  List<StorageDrawer> drawers() {
    return drawers;
  }

  Map<UUID, CymbalFacts> facts() {
    return facts;
  }
}
