package com.cymbalvault.storage.api;

import com.cymbalvault.shared.domain.DomainEvent;
import java.time.Instant;
import java.util.UUID;

/** A cymbal was physically taken out of a drawer. */
public record CymbalRemovedFromCompartment(
    UUID eventId, Instant occurredAt, UUID cymbalId, UUID compartmentId) implements DomainEvent {}
