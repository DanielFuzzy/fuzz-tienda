package com.cymbalvault.storage.api;

import java.util.Set;
import java.util.UUID;

/**
 * Tells other modules which cymbals stand in the two flight cases right now, as the owner confirmed
 * it. Deliberately only that: in which drawer or column one stands never leaves this module.
 */
public interface StoredCymbalPresence {

  /** Without planned places, other storage units, and whatever was taken out. In no order. */
  Set<UUID> inTheCases();
}
