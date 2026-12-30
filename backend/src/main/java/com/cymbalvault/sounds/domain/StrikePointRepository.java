package com.cymbalvault.sounds.domain;

import java.util.Map;
import java.util.UUID;

/** Only the points that the owner has placed on one cymbal, by category. */
public interface StrikePointRepository {

  Map<UUID, StrikePoint> of(UUID cymbalId);

  void replace(UUID cymbalId, Map<UUID, StrikePoint> points);
}
