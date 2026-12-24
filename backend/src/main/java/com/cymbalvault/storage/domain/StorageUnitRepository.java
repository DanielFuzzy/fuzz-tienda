package com.cymbalvault.storage.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Removed units are never returned, but stay in the placement history. */
public interface StorageUnitRepository {

  /** Sorted by name. */
  List<StorageUnit> findAll();

  Optional<StorageUnit> findById(UUID id);

  Optional<StorageUnit> findByStack(UUID stackId);

  /** The unit in which the cymbal is stored now. */
  Optional<StorageUnit> findByCymbal(UUID cymbalId);

  /** Also opens and closes placements in the history, dated with the given moment. */
  void save(StorageUnit unit, Instant now);

  void remove(StorageUnit unit, Instant now);
}
