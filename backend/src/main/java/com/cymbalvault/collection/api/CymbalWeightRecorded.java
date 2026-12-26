package com.cymbalvault.collection.api;

import com.cymbalvault.shared.domain.DomainEvent;
import java.time.Instant;
import java.util.UUID;

/**
 * The weight of a registered cymbal, or what is known about its origin, changed. Null is unknown.
 */
public record CymbalWeightRecorded(
    UUID eventId, Instant occurredAt, UUID cymbalId, Integer weightGrams, boolean measured)
    implements DomainEvent {}
