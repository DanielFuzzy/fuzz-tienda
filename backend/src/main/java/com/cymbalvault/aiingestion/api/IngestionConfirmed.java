package com.cymbalvault.aiingestion.api;

import com.cymbalvault.shared.domain.DomainEvent;
import java.time.Instant;
import java.util.UUID;

/** The owner reviewed everything and registered the cymbal. */
public record IngestionConfirmed(UUID eventId, Instant occurredAt, UUID sessionId, UUID cymbalId)
    implements DomainEvent {}
