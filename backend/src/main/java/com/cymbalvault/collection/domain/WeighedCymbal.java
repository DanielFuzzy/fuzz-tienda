package com.cymbalvault.collection.domain;

import java.math.BigDecimal;
import java.util.UUID;

/** A cymbal that the owner has put on a scale. */
public record WeighedCymbal(
    UUID id,
    String name,
    UUID modelId,
    UUID manufacturerId,
    String productLine,
    CymbalType type,
    BigDecimal diameterInches,
    int grams) {}
