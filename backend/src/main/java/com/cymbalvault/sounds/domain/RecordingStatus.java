package com.cymbalvault.sounds.domain;

/** Files that were uploaded but not yet assigned to a category have no recording at all. */
public enum RecordingStatus {
  QUEUED,
  PROCESSING,
  /** Its latest version waits for the owner. An earlier one may still be public. */
  NEEDS_REVIEW,
  APPROVED,
  REJECTED,
  FAILED,
  /** Another recording of the same category was approved later. */
  SUPERSEDED
}
