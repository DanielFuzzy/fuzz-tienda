package com.cymbalvault.studio.domain;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface StudioPhotoRepository {

  /** Returns false if this source is already being worked on. */
  boolean add(StudioPhoto photo);

  /** Fails when the photo has changed since it was loaded. */
  void save(StudioPhoto photo);

  Optional<StudioPhoto> findById(UUID id);

  /** Whether this source was ever worked on, even if that was rejected. */
  boolean known(UUID sourceId);

  /** Everything that was not rejected, oldest first. */
  List<StudioPhoto> findCurrent(UUID cymbalId);

  void add(Composition composition);

  Optional<Composition> findComposition(UUID id);

  /** Notes that the picture is there. Doing it twice changes nothing. */
  void finished(UUID compositionId);

  /** Every finished picture of the photos of this cymbal, newest first. */
  List<Composition> findCompositions(UUID cymbalId);

  /** Notes that the cymbal of this photo was stored as a picture of its own. */
  void faceMade(UUID photoId, Instant at);

  /** Accepted photos of a front or back whose cymbal was stored on its own, newest first. */
  List<StudioPhoto> findWithFace(Collection<UUID> cymbalIds);

  /** Measuring again replaces what was measured before. */
  void keepSight(UUID photoId, Sight sight, Instant at);

  /** Photos that were not measured are absent. */
  Map<UUID, Sight> sights(Collection<UUID> photoIds);
}
