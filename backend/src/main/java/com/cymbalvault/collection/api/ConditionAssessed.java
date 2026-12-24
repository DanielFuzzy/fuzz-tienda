package com.cymbalvault.collection.api;

import com.cymbalvault.shared.domain.DomainEvent;
import java.time.Instant;
import java.util.UUID;

/** A new condition observation was added to a cymbal's history. */
public record ConditionAssessed(
    UUID eventId, Instant occurredAt, UUID cymbalId, UUID assessmentId, String grade)
    implements DomainEvent {}
