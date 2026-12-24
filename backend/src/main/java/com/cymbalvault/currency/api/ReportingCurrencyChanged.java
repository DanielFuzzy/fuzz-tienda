package com.cymbalvault.currency.api;

import com.cymbalvault.shared.domain.DomainEvent;
import java.time.Instant;
import java.util.UUID;

/** Totals are wanted in another currency. Original amounts are not affected. */
public record ReportingCurrencyChanged(UUID eventId, Instant occurredAt, String currency)
    implements DomainEvent {}
