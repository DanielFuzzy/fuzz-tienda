package com.cymbalvault.sounds.domain;

/** Hints for the owner. They come from simple measurements and can be wrong. */
public enum Flag {
  /** The loudest parts are cut off, which cannot be repaired. */
  CLIPPED,
  /** Still quiet, because raising it further would mostly raise the noise. */
  QUIET,
  NOISY,
  /** The cymbal still sounds when the recording ends. */
  DECAY_CUT_OFF,
  /** Where the sound ends was not clear, so nothing was cut at the end. */
  END_UNSURE,
  /** Parts of the file could not be read. */
  DAMAGED
}
