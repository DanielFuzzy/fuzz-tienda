package com.cymbalvault.studio.api;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The pictures of photoshoots that the owner has put on show. Drafts never get here. */
public interface PublishedShoots {

  /**
   * @param role HERO, ALTERNATE, REVERSE, SIDE_PROFILE or DETAIL
   * @param mediaId the photo that it was made from
   * @param box where the whole cymbal is, or null for close-ups
   */
  record Shot(UUID id, String role, UUID mediaId, Box box) {}

  /** Shares of the picture, from its upper left corner. */
  record Box(double x, double y, double width, double height) {}

  enum File {
    LARGE,
    SMALL,
    /** The room without the cymbal. Only for those with a box. */
    STAGE,
    /** The cymbal alone, as large as its box. */
    CYMBAL
  }

  /** The hero first. Cymbals without any are absent. */
  Map<UUID, List<Shot>> of(Collection<UUID> cymbalIds);

  /** A WebP. Fails unless the picture is on show for this cymbal. */
  byte[] file(UUID cymbalId, UUID shotId, File file);
}
