package com.cymbalvault.shopping.domain;

import java.time.Instant;
import java.util.UUID;

/** One cymbal in one of a person's lists. */
public record ShopEntry(UUID cymbalId, Instant addedAt) {}
