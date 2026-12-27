package com.cymbalvault.media.api;

import com.cymbalvault.shared.domain.DomainEvent;
import java.time.Instant;
import java.util.UUID;

/** The owner chose another picture to represent a cymbal. */
public record MainPictureChosen(UUID eventId, Instant occurredAt, UUID mediaId, UUID cymbalId)
    implements DomainEvent {}
