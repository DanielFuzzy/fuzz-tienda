package com.cymbalvault.storage.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Read port for past and present placements. */
public interface PlacementHistory {

  /** The end is null while the cymbal is still there. */
  record Placement(
      UUID cymbalId, String unitName, String stackName, Instant placedAt, Instant endedAt) {}

  /** Newest first. */
  List<Placement> of(UUID cymbalId);

  /** The latest placements of any cymbal that is still there, newest first. */
  List<Placement> latest(int count);
}
