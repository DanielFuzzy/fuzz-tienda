package com.cymbalvault.storage.domain;

import java.math.BigDecimal;
import java.util.UUID;

/** What storage needs to know about a cymbal. The weight is null when it was never measured. */
public record CymbalFacts(UUID id, String type, BigDecimal diameterInches, Integer weightGrams) {}
