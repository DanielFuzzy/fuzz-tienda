package com.cymbalvault.collection.api;

import com.cymbalvault.shared.domain.DomainEvent;
import java.time.Instant;
import java.util.UUID;

/** A cymbal left the active collection. Its record is kept. */
public record CymbalArchived(UUID eventId, Instant occurredAt, UUID cymbalId, String reason)
    implements DomainEvent {}
