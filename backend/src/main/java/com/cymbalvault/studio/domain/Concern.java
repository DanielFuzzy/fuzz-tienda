package com.cymbalvault.studio.domain;

/** Why the owner should look closely. */
public enum Concern {
  RIM_PARTLY_HIDDEN,
  HOLE_NOT_FOUND,
  /** Much more than a stand was cut away, for example a second cymbal. */
  MUCH_LEFT_OUT,
  SOFT_EDGE,
  SMALL_PHOTO,
  DARK_PHOTO,
  /** The two cymbals of a pair differ in size, so the scale follows the front one. */
  PAIR_SIZES_DIFFER,
  /** Another photo of the same cymbal looks almost the same. */
  SIMILAR_PHOTO
}
