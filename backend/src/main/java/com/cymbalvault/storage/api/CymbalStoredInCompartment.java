package com.cymbalvault.storage.api;

import com.cymbalvault.shared.domain.DomainEvent;
import java.time.Instant;
import java.util.UUID;

/**
 * A cymbal physically stands in a compartment of a drawer, at the given index from 0 at the front.
 * The origin is null when it was not in a drawer before, and the same one when it was reordered.
 */
public record CymbalStoredInCompartment(
    UUID eventId,
    Instant occurredAt,
    UUID cymbalId,
    UUID fromCompartmentId,
    UUID toCompartmentId,
    int frontToBack)
    implements DomainEvent {}
