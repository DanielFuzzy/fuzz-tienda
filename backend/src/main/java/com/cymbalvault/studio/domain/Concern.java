package com.cymbalvault.studio.domain;

/** Why the owner should look closely. */
public enum Concern {
  RIM_PARTLY_HIDDEN,
  HOLE_NOT_FOUND,
  SOFT_EDGE,
  SMALL_PHOTO,
  /** Another photo of the same cymbal looks almost the same. */
  SIMILAR_PHOTO
}
