package com.cymbalvault.sounds.domain;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RecordingRepository {

  /** False when there already is one of the same file. */
  boolean add(Recording recording);

  /** Fails when the recording has changed since it was loaded. */
  void save(Recording recording);

  Optional<Recording> find(UUID id);

  Optional<Recording> findByMedia(UUID mediaId);

  /** The latest first. */
  List<Recording> of(Collection<UUID> cymbalIds);
}
