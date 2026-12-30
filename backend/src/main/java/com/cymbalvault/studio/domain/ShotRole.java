package com.cymbalvault.studio.domain;

/** What a picture of a photoshoot is for, in the order visitors see them. */
public enum ShotRole {
  HERO,
  ALTERNATE,
  REVERSE,
  SIDE_PROFILE,
  DETAIL,
  /** Where the cymbal is struck when a recording is played. Not among the photos. */
  PLAYING
}
