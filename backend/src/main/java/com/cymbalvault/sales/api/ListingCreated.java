package com.cymbalvault.sales.api;

import com.cymbalvault.shared.domain.DomainEvent;
import java.time.Instant;
import java.util.UUID;

/** The owner wants to sell a cymbal. */
public record ListingCreated(UUID eventId, Instant occurredAt, UUID listingId, UUID cymbalId)
    implements DomainEvent {}
