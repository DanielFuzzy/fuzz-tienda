package com.cymbalvault.acquisition.api;

import com.cymbalvault.shared.domain.DomainEvent;
import java.time.Instant;
import java.util.UUID;

/** The record of an acquisition was edited. */
public record AcquisitionCorrected(
    UUID eventId, Instant occurredAt, UUID acquisitionId, UUID cymbalId) implements DomainEvent {}
