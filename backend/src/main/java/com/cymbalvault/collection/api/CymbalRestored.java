package com.cymbalvault.collection.api;

import com.cymbalvault.shared.domain.DomainEvent;
import java.time.Instant;
import java.util.UUID;

/** An archived cymbal returned to the active collection. */
public record CymbalRestored(UUID eventId, Instant occurredAt, UUID cymbalId)
    implements DomainEvent {}
