package com.cymbalvault.valuation.api;

import com.cymbalvault.shared.domain.DomainEvent;
import java.time.Instant;
import java.util.UUID;

/** Somebody estimated what a cymbal is worth. */
public record ValuationRecorded(UUID eventId, Instant occurredAt, UUID valuationId, UUID cymbalId)
    implements DomainEvent {}
