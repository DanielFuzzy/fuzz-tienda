package com.cymbalvault.sales.api;

import com.cymbalvault.shared.domain.DomainEvent;
import java.time.Instant;
import java.util.UUID;

/** A listing moved on, for example to EXPORTED, PUBLISHED or SOLD. */
public record ListingStatusChanged(
    UUID eventId, Instant occurredAt, UUID listingId, UUID cymbalId, String status)
    implements DomainEvent {}
