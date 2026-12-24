package com.cymbalvault.collection.api;

import com.cymbalvault.shared.domain.DomainEvent;
import java.time.Instant;
import java.util.UUID;

/** A physical cymbal received its permanent identity. */
public record CymbalRegistered(UUID eventId, Instant occurredAt, UUID cymbalId, UUID modelId)
    implements DomainEvent {}
