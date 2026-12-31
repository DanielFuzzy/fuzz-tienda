package com.cymbalvault.marketwatch.api;

import com.cymbalvault.shared.domain.DomainEvent;
import java.time.Instant;
import java.util.UUID;

/**
 * The owner says they bought a find. Nothing is registered from it: whoever listens may only offer
 * the owner a way that fits the kind of equipment, such as registering a cymbal.
 *
 * @param category a name of the categories of Gear Scout, such as CYMBALS or MICROPHONES
 */
public record OpportunityPurchased(
    UUID eventId,
    Instant occurredAt,
    UUID offerId,
    String provider,
    String category,
    String title,
    String url)
    implements DomainEvent {}
