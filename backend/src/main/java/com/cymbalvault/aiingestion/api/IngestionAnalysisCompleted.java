package com.cymbalvault.aiingestion.api;

import com.cymbalvault.shared.domain.DomainEvent;
import java.time.Instant;
import java.util.UUID;

/** Suggestions are ready for the owner to review. Nothing has been saved to the collection. */
public record IngestionAnalysisCompleted(
    UUID eventId, Instant occurredAt, UUID sessionId, int proposals) implements DomainEvent {}
