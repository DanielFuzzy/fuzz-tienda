package com.cymbalvault.media.domain;

/**
 * What a file is for. Inspection pictures document defects and never represent the cymbal.
 * Evidence, such as a receipt or a screenshot of a listing, belongs to an acquisition. Studio
 * pictures are made by the vault from another picture and are never uploaded.
 */
public enum MediaKind {
  PHOTO(50),
  INSPECTION(50),
  RECORDING(300),
  EVIDENCE(50),
  STUDIO(50);

  private final int maxMegabytes;

  MediaKind(int maxMegabytes) {
    this.maxMegabytes = maxMegabytes;
  }

  public boolean accepts(FileFormat format) {
    return switch (this) {
      case PHOTO, INSPECTION -> format.isImage();
      case RECORDING -> format.isAudio();
      case EVIDENCE -> format.isImage() || format == FileFormat.PDF;
      case STUDIO -> false;
    };
  }

  public int maxMegabytes() {
    return maxMegabytes;
  }

  public long maxBytes() {
    return maxMegabytes * 1_000_000L;
  }
}
