package com.cymbalvault.media.domain;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Removed assets are never returned. */
public interface MediaAssetRepository {

  void add(MediaAsset asset);

  /** Fails when the asset has changed since it was loaded. */
  void save(MediaAsset asset);

  Optional<MediaAsset> findById(UUID id);

  /** Everything that has arrived, oldest first. */
  List<MediaAsset> findUploaded(Collection<UUID> cymbalIds);

  /** Forgets uploads that were allowed before the given time and never confirmed. */
  int deletePendingBefore(Instant time);
}
