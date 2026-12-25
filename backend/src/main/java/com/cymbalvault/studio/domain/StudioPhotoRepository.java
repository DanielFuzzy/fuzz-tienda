package com.cymbalvault.studio.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StudioPhotoRepository {

  /** Returns false if this source is already being worked on. */
  boolean add(StudioPhoto photo);

  /** Fails when the photo has changed since it was loaded. */
  void save(StudioPhoto photo);

  Optional<StudioPhoto> findById(UUID id);

  /** Everything that was not rejected, oldest first. */
  List<StudioPhoto> findCurrent(UUID cymbalId);
}
