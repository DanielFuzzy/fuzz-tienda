package com.cymbalvault.storage.domain;

import com.cymbalvault.shared.domain.Text;
import java.time.Instant;
import java.util.UUID;

/** Something the owner confirmed to have done with a cymbal in the drawers. It never changes. */
public record StorageMovement(
    UUID id, UUID cymbalId, Kind kind, Place from, Place to, String reason, Instant occurredAt) {

  public enum Kind {
    PLACED,
    MOVED,
    REORDERED,
    /** Out for now. The place it came from is remembered. */
    TAKEN_OUT,
    RETURNED,
    LEFT_COLLECTION
  }

  /** Either a stack of another storage unit, or a compartment and the index from its front. */
  public record Place(UUID stackId, UUID compartmentId, Integer frontToBack) {

    public static Place stack(UUID stackId) {
      return new Place(stackId, null, null);
    }

    public static Place compartment(UUID compartmentId, int frontToBack) {
      return new Place(null, compartmentId, frontToBack);
    }
  }

  public StorageMovement {
    reason = Text.optional(reason, "Reason", 500);
  }

  static StorageMovement of(
      UUID cymbalId, Kind kind, Place from, Place to, String reason, Instant now) {
    return new StorageMovement(UUID.randomUUID(), cymbalId, kind, from, to, reason, now);
  }
}
