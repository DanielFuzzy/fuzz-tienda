package com.cymbalvault.studio.domain;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PhotoshootRepository {

  /** A picture that visitors see. */
  record PublishedShot(UUID cymbalId, UUID photoId, Shot shot) {}

  void add(Photoshoot shoot);

  /** Fails when the photoshoot has changed since it was loaded. */
  void save(Photoshoot shoot);

  /** Takes the pictures of the cymbal's other photoshoots off the show. They are kept. */
  void hideOthers(Photoshoot shoot);

  Optional<Photoshoot> find(UUID id);

  Optional<Photoshoot> findByShot(UUID shotId);

  /** The latest first. */
  List<Photoshoot> ofCymbal(UUID cymbalId);

  /** In the order of their roles. */
  List<PublishedShot> published(Collection<UUID> cymbalIds);
}
