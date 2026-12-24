package com.cymbalvault.media.domain;

/** The optimized WebP versions of a picture. Smaller originals are never enlarged. */
public enum Variant {
  THUMBNAIL(400, 75),
  STANDARD(1600, 82),
  DETAIL(2560, 90);

  private final int maxPixels;
  private final int quality;

  Variant(int maxPixels, int quality) {
    this.maxPixels = maxPixels;
    this.quality = quality;
  }

  public int maxPixels() {
    return maxPixels;
  }

  public int quality() {
    return quality;
  }
}
