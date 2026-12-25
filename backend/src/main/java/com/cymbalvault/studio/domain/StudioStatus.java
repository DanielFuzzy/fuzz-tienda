package com.cymbalvault.studio.domain;

public enum StudioStatus {
  /** Being cut out in the background. */
  ANALYZING,
  /** The owner looks at the result and says what the photo shows. */
  NEEDS_REVIEW,
  /** The cut-out is right. Waits for a background, or for the owner to have the picture made. */
  ACCEPTED,
  /** The finished picture is being made in the background. */
  COMPOSING,
  /** The owner compares the finished picture with the photo. */
  COMPOSED,
  /** Approved, and one of the pictures of the cymbal. */
  READY,
  REJECTED,
  /** Nothing usable came out. The photo itself is as it was. */
  FAILED
}
