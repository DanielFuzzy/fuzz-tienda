package com.cymbalvault.sounds.application;

import com.cymbalvault.sounds.domain.Mastering;

/**
 * What the owner of the server has configured.
 *
 * @param mostSeconds of a recording
 * @param mostMegabytes of its file
 */
public record SoundLimits(int mostSeconds, int mostMegabytes, Mastering.Settings mastering) {}
