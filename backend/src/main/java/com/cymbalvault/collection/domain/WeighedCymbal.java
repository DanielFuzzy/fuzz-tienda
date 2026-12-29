package com.cymbalvault.collection.domain;

import java.util.UUID;

/** A cymbal that the owner has put on a scale. */
public record WeighedCymbal(UUID id, String displayName, CymbalTraits traits, int grams) {}
