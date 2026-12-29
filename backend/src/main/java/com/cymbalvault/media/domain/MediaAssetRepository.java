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

  /** True for removed assets too. */
  boolean exists(UUID id);

  /** Everything that has arrived for these cymbals except evidence, oldest first. */
  List<MediaAsset> findUploaded(Collection<UUID> cymbalIds);

  /** The evidence that has arrived for an acquisition, oldest first. */
  List<MediaAsset> findEvidence(UUID acquisitionId);

  /** Everything that has arrived for an intake, oldest first. */
  default List<MediaAsset> findIntake(UUID intakeId) {
    return findIntakes(List.of(intakeId));
  }

  List<MediaAsset> findIntakes(Collection<UUID> intakeIds);

  /** The intakes with a waiting photo that shows a QR code with exactly this content. */
  List<UUID> findIntakesWith(String code);

  /** Forgets uploads that were allowed before the given time and never confirmed. */
  int deletePendingBefore(Instant time);
}
