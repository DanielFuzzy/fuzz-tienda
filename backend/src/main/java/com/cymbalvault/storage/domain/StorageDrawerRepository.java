package com.cymbalvault.storage.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The two drawers exist from the start and are never added or removed. */
public interface StorageDrawerRepository {

  /** Drawer 1, then drawer 2. */
  List<StorageDrawer> findAll();

  Optional<StorageDrawer> findById(UUID id);

  Optional<StorageDrawer> findByCymbal(UUID cymbalId);

  /** Also opens and closes stays in the history, dated with the given moment. */
  void save(StorageDrawer drawer, Instant now);
}
