package com.cymbalvault.media.api;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The pictures of a cymbal that anybody may see: finished studio pictures and photos. Inspection
 * pictures, receipts and recordings are never among them.
 */
public interface ShowroomPhotos {

  enum Size {
    SMALL,
    LARGE
  }

  /**
   * By cymbal, the best first. A photo that has a studio picture is replaced by it. Cymbals without
   * a picture are absent.
   */
  Map<UUID, List<UUID>> of(Collection<UUID> cymbalIds);

  /** A WebP without location or other metadata. The caller checks that it may be shown. */
  byte[] picture(UUID mediaId, Size size);
}
