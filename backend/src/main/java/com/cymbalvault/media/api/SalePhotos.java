package com.cymbalvault.media.api;

import java.util.List;
import java.util.UUID;

/** Lets another module show pictures of a cymbal to buyers. */
public interface SalePhotos {

  /** The ids of all usable pictures of a cymbal, in the order that suits a buyer best. */
  record Choice(List<UUID> usable, List<UUID> suggested) {}

  /**
   * Suggests finished studio pictures first, then the main picture, other photos and pictures of
   * damage. A photo that has a studio picture is usable, but not suggested as well.
   */
  Choice ofCymbal(UUID cymbalId);

  /** An upright sRGB JPEG without location or other metadata, shrunk to the given size. */
  byte[] jpeg(UUID mediaId, int maxPixels);
}
