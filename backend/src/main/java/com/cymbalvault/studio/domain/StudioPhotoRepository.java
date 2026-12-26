package com.cymbalvault.studio.domain;

import java.time.Instant;
import java.util.Collection;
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

  /** Notes that the cymbal of this photo was stored as a picture of its own. */
  void faceMade(UUID photoId, Instant at);

  /** Accepted photos of a front or back whose cymbal was stored on its own, newest first. */
  List<StudioPhoto> findWithFace(Collection<UUID> cymbalIds);
}
