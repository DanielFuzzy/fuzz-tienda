package com.cymbalvault.media.api;

import com.cymbalvault.shared.domain.DomainEvent;
import java.time.Instant;
import java.util.UUID;

/**
 * Every optimized version of a picture is stored. The cymbal is null while the file waits in an
 * intake.
 */
public record MediaProcessingCompleted(
    UUID eventId, Instant occurredAt, UUID mediaId, UUID cymbalId) implements DomainEvent {}
