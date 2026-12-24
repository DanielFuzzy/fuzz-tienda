package com.cymbalvault.media.api;

import com.cymbalvault.shared.domain.DomainEvent;
import java.time.Instant;
import java.util.UUID;

/** A file arrived in the vault and its content was checked. */
public record MediaUploaded(UUID eventId, Instant occurredAt, UUID mediaId, UUID cymbalId)
    implements DomainEvent {}
