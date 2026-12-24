package com.cymbalvault.media.domain;

/** What a file is for. Inspection pictures document defects and never represent the cymbal. */
public enum MediaKind {
  PHOTO(true, 50),
  INSPECTION(true, 50),
  RECORDING(false, 300);

  private final boolean image;
  private final int maxMegabytes;

  MediaKind(boolean image, int maxMegabytes) {
    this.image = image;
    this.maxMegabytes = maxMegabytes;
  }

  public boolean isImage() {
    return image;
  }

  public boolean accepts(FileFormat format) {
    return format.isImage() == image;
  }

  public int maxMegabytes() {
    return maxMegabytes;
  }

  public long maxBytes() {
    return maxMegabytes * 1_000_000L;
  }
}
