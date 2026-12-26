package com.cymbalvault.sales.domain;

import java.util.Set;

/** Where a listing stands. Everything after EXPORTED is what the owner reports. */
public enum ListingStatus {
  /** Being written, and waiting for the owner to approve it. */
  DRAFT,
  /** Approved, so it may be exported. */
  READY,
  /** In a file for the publishing program. Nobody knows yet whether it was published. */
  EXPORTED,
  /** The publishing program or the marketplace refused it. */
  FAILED,
  PUBLISHED,
  PAUSED,
  RESERVED,
  SOLD,
  /** Withdrawn without a sale. */
  REMOVED;

  /** Whether it still stands in the way of another listing for the same cymbal. */
  public boolean active() {
    return this != SOLD && this != REMOVED;
  }

  public boolean editable() {
    return this == DRAFT || this == READY || this == EXPORTED || this == FAILED;
  }

  boolean exportable() {
    return this == READY || this == EXPORTED || this == FAILED;
  }

  /** What the owner can report next. */
  public Set<ListingStatus> reportable() {
    return switch (this) {
      case DRAFT, READY -> Set.of(REMOVED);
      case EXPORTED -> Set.of(PUBLISHED, FAILED, REMOVED);
      case FAILED -> Set.of(PUBLISHED, REMOVED);
      case PUBLISHED -> Set.of(PAUSED, RESERVED, SOLD, REMOVED);
      case PAUSED, RESERVED -> Set.of(PUBLISHED, SOLD, REMOVED);
      case SOLD, REMOVED -> Set.of();
    };
  }
}
