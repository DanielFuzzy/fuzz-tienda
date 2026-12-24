package com.cymbalvault.shared.domain;

import java.time.Instant;
import java.util.UUID;

/** A business fact that has already happened. Implementations are immutable. */
public interface DomainEvent {

  UUID eventId();

  Instant occurredAt();
}
