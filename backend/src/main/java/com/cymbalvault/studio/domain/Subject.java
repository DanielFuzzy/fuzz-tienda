package com.cymbalvault.studio.domain;

import java.math.BigDecimal;

/**
 * What is about to be placed in front of a background.
 *
 * @param diameterInches null when it is unknown
 * @param width how wide everything is that was cut out, in diameters. More than 1 for a pair
 * @param height the same from top to bottom
 */
public record Subject(
    Profile profile, StudioView view, BigDecimal diameterInches, double width, double height) {}
