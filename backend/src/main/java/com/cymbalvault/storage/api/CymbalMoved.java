package com.cymbalvault.storage.api;

import com.cymbalvault.shared.domain.DomainEvent;
import java.time.Instant;
import java.util.UUID;

/**
 * A cymbal was physically moved. The origin is null when it was not stored before, the destination
 * and position are null when it was taken out. Positions count from 0 at the bottom.
 */
public record CymbalMoved(
    UUID eventId,
    Instant occurredAt,
    UUID cymbalId,
    UUID fromStackId,
    UUID toStackId,
    Integer position)
    implements DomainEvent {}
