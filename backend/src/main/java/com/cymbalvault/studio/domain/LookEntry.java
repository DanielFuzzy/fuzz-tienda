package com.cymbalvault.studio.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * One version of a part of the look. Entries never change, so that every picture can tell what it
 * was made with. The newest one of each part counts.
 *
 * @param fileId several entries share a file when only the placement was changed
 * @param placement null for the logo
 */
public record LookEntry(
    UUID id, LookPart part, UUID fileId, Placement placement, Instant createdAt) {

  public LookEntry {
    if (part.background() != (placement != null)) {
      throw new IllegalArgumentException("Exactly the backgrounds have a placement");
    }
  }
}
