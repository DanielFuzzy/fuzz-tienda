package com.cymbalvault.studio.domain;

public enum ShootStatus {
  /** The owner can still change what is made of which photo. */
  DRAFT,
  /** Waits for its room, which may have to be painted first. */
  QUEUED,
  GENERATING,
  REVIEW,
  /** Some pictures are approved, but visitors don't see this state of the photoshoot. */
  PARTIALLY_APPROVED,
  /** The owner has put the approved pictures on show. */
  APPROVED,
  FAILED,
  CANCELLED
}
