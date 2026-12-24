package com.cymbalvault.identity.api;

import com.cymbalvault.shared.domain.DomainEvent;
import java.time.Instant;
import java.util.UUID;

/** A QR label now identifies a cymbal. */
public record QrLabelAssigned(UUID eventId, Instant occurredAt, UUID labelId, UUID cymbalId)
    implements DomainEvent {}
