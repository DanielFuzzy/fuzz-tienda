package com.cymbalvault.media.api;

import com.cymbalvault.shared.domain.DomainEvent;
import java.time.Instant;
import java.util.UUID;

/** A picture could not be optimized. Its original is safe. */
public record MediaProcessingFailed(UUID eventId, Instant occurredAt, UUID mediaId, UUID cymbalId)
    implements DomainEvent {}
