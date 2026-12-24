package com.cymbalvault.identity.api;

import com.cymbalvault.shared.domain.DomainEvent;
import java.time.Instant;
import java.util.UUID;

/** A QR label no longer identifies the cymbal it was assigned to. */
public record QrLabelReleased(
    UUID eventId, Instant occurredAt, UUID labelId, UUID cymbalId, String newStatus)
    implements DomainEvent {}
