package com.cymbalvault.media.api;

import com.cymbalvault.shared.domain.DomainEvent;
import java.time.Instant;
import java.util.UUID;

/** Every optimized version of a picture is stored. */
public record MediaProcessingCompleted(
    UUID eventId, Instant occurredAt, UUID mediaId, UUID cymbalId) implements DomainEvent {}
