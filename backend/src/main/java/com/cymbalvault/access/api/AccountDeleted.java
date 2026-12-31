package com.cymbalvault.access.api;

import com.cymbalvault.shared.domain.DomainEvent;
import java.time.Instant;
import java.util.UUID;

/**
 * An account is gone for good. Whatever other modules kept for it goes too. Published in the
 * transaction that deletes it, so either both happen or neither.
 */
public record AccountDeleted(UUID eventId, Instant occurredAt, UUID accountId)
    implements DomainEvent {}
