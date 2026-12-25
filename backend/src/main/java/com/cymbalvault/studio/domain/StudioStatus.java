package com.cymbalvault.studio.domain;

public enum StudioStatus {
  /** Being cut out in the background. */
  ANALYZING,
  /** The owner looks at the result and says what the photo shows. */
  NEEDS_REVIEW,
  ACCEPTED,
  REJECTED,
  /** Nothing usable came out. The photo itself is as it was. */
  FAILED
}
