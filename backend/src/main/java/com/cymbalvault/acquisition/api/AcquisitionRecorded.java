package com.cymbalvault.acquisition.api;

import com.cymbalvault.shared.domain.DomainEvent;
import java.time.Instant;
import java.util.UUID;

/** It is now known how a cymbal came into the collection. */
public record AcquisitionRecorded(
    UUID eventId, Instant occurredAt, UUID acquisitionId, UUID cymbalId) implements DomainEvent {}
