package com.cymbalvault.studio.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * An empty room that cymbals are put into. It never shows a cymbal itself, never changes, and can
 * serve many photoshoots.
 *
 * @param prompt what was asked for, or null when nobody was asked
 * @param checksum SHA-256 of the file
 */
public record Scene(
    UUID id,
    ShootStyle style,
    Origin origin,
    String provider,
    String model,
    String generationId,
    Integer promptVersion,
    String prompt,
    String checksum,
    Instant createdAt,
    String createdBy) {

  public enum Origin {
    /** Comes with the application. */
    BUILT_IN,
    /** Painted by an AI, without knowing the cymbal. */
    GENERATED,
    /** A picture of the owner's. */
    UPLOADED
  }
}
