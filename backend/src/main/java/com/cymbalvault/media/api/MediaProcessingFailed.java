package com.cymbalvault.media.api;

import com.cymbalvault.shared.domain.DomainEvent;
import java.time.Instant;
import java.util.UUID;

/**
 * A picture could not be optimized. Its original is safe. The cymbal is null while the file waits
 * in an intake.
 *
 * @param intakeId where the file waits or arrived, or null when it was added to a cymbal
 */
public record MediaProcessingFailed(
    UUID eventId, Instant occurredAt, UUID mediaId, UUID cymbalId, UUID intakeId)
    implements DomainEvent {}
