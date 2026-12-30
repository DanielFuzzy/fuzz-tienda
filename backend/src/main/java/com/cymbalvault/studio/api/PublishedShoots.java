package com.cymbalvault.studio.api;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The pictures of photoshoots that the owner has put on show. Drafts never get here. */
public interface PublishedShoots {

  /**
   * @param role HERO, ALTERNATE, REVERSE, SIDE_PROFILE, DETAIL or PLAYING
   * @param mediaId the photo that it was made from
   * @param box where the whole cymbal is, or null for close-ups
   * @param rim how it lies there, or null for close-ups and older pictures
   */
  record Shot(UUID id, String role, UUID mediaId, Box box, Rim rim) {}

  /** Shares of the picture, from its upper left corner. */
  record Box(double x, double y, double width, double height) {}

  /**
   * The rim is an ellipse. Places are shares of the picture.
   *
   * @param x middle of the rim
   * @param diameter its long axis as a share of the width
   * @param roundness its short axis compared to the long one
   * @param towards where the cymbal faces, in degrees: 90 is up, 0 is right
   * @param holeX where it is held
   * @param held whether there is a picture of what lies in front of it
   */
  record Rim(
      double x,
      double y,
      double diameter,
      double roundness,
      double towards,
      double holeX,
      double holeY,
      boolean held) {}

  enum File {
    LARGE,
    SMALL,
    /** The room without the cymbal. Only for those with a box. */
    STAGE,
    /** The cymbal alone, as large as its box. */
    CYMBAL,
    /** What holds the cymbal from above, as large as the picture. Only for those that are held. */
    MOUNT
  }

  /** The hero first. Cymbals without any are absent. */
  Map<UUID, List<Shot>> of(Collection<UUID> cymbalIds);

  /** A WebP. Fails unless the picture is on show for this cymbal. */
  byte[] file(UUID cymbalId, UUID shotId, File file);
}
