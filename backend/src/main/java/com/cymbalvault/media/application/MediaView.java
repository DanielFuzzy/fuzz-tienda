package com.cymbalvault.media.application;

import com.cymbalvault.media.domain.MediaDetails;
import com.cymbalvault.media.domain.MediaKind;
import com.cymbalvault.media.domain.MediaStatus;
import com.cymbalvault.media.domain.Orientation;
import java.time.Instant;
import java.util.UUID;

/**
 * A file as the interface shows it. Links are null while there is nothing to link to. Only studio
 * pictures are derived from another one.
 */
public record MediaView(
    UUID id,
    MediaKind kind,
    MediaStatus status,
    String fileName,
    long sizeBytes,
    Instant uploadedAt,
    String failure,
    MediaDetails details,
    boolean cover,
    Integer width,
    Integer height,
    Links links,
    UUID derivedFrom,
    PhotoOrientation orientation,
    long version) {

  /** Null for everything that can't be turned. */
  public record PhotoOrientation(Orientation.Status status, boolean turned) {}

  /**
   * Pictures have three sizes, and recordings and documents an original to open. The links work for
   * a few minutes and give access to anyone who has them.
   */
  public record Links(
      String thumbnail, String standard, String detail, String original, String download) {
    @Override
    public String toString() {
      return "Links[hidden]";
    }
  }
}
