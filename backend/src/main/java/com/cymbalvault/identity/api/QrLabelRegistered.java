package com.cymbalvault.identity.api;

import com.cymbalvault.shared.domain.DomainEvent;
import java.time.Instant;
import java.util.UUID;

/** A QR label, generated or preprinted, became known to the vault. */
public record QrLabelRegistered(UUID eventId, Instant occurredAt, UUID labelId, String origin)
    implements DomainEvent {}
