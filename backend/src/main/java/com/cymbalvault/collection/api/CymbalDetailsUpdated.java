package com.cymbalvault.collection.api;

import com.cymbalvault.shared.domain.DomainEvent;
import java.time.Instant;
import java.util.UUID;

/** The recorded details of a cymbal changed. */
public record CymbalDetailsUpdated(UUID eventId, Instant occurredAt, UUID cymbalId)
    implements DomainEvent {}
