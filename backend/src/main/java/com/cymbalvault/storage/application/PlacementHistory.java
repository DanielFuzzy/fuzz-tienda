package com.cymbalvault.storage.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Read port for past and present placements. */
public interface PlacementHistory {

  /** The end is null while the cymbal is still there. A drawer has columns instead of stacks. */
  record Placement(
      UUID cymbalId,
      String unitName,
      String stackName,
      Instant placedAt,
      Instant endedAt,
      boolean inDrawer) {}

  /** Newest first. */
  List<Placement> of(UUID cymbalId);

  /** The latest placements of any cymbal that is still there, newest first. */
  List<Placement> latest(int count);
}
