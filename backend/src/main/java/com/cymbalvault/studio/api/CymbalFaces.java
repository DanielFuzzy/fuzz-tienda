package com.cymbalvault.studio.api;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The sides of single cymbals, cut out of their own photos and checked by the owner. A side without
 * such a photo is absent. It is never made up or taken from another cymbal.
 */
public interface CymbalFaces {

  enum Side {
    FRONT,
    BACK
  }

  /** The photo behind each known side, by cymbal. */
  Map<UUID, Map<Side, UUID>> of(Collection<UUID> cymbalIds);

  /** A square WebP with the cymbal alone, from rim to rim, on a transparent ground. */
  Optional<byte[]> picture(UUID cymbalId, Side side);
}
