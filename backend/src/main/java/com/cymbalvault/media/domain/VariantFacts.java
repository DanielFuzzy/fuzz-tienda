package com.cymbalvault.media.domain;

/** Measured from the stored result, not from what was asked for. */
public record VariantFacts(int width, int height, long sizeBytes) {}
