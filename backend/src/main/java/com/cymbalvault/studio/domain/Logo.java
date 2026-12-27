package com.cymbalvault.studio.domain;

import java.time.Instant;
import java.util.UUID;

/** One version of the logo. Versions never change, and the newest one counts. */
public record Logo(UUID id, UUID fileId, Instant createdAt) {}
