package com.cymbalvault.studio.domain;

/**
 * What a photo itself says about how it was taken.
 *
 * @param light where most of the light on the metal comes from
 */
public record Sight(Pose pose, Light light, Warmth warmth) {}
