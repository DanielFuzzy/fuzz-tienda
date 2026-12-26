package com.cymbalvault.storage.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PlacementPlanRepository {

  void add(PlacementPlan plan);

  /** Fails when the plan has changed since it was loaded. */
  void save(PlacementPlan plan);

  Optional<PlacementPlan> findById(UUID id);

  /** The plans in which this registered cymbal still waits for its place. */
  List<PlacementPlan> findWaitingFor(UUID cymbalId);

  /** Plans with registered cymbals that wait for their place, newest first. */
  List<PlacementPlan> findUnfinished();
}
