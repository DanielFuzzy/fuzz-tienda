package com.cymbalvault.sounds.domain;

import java.util.UUID;

/**
 * A way to play a cymbal.
 *
 * @param key never changes, whatever it is called
 * @param builtIn whether the label is one that the pages can translate
 */
public record Category(UUID id, String key, String label, boolean builtIn) {}
