package com.cymbalvault.studio.domain;

public enum ShotStatus {
  /** Chosen for the photoshoot, which has not started. */
  PLANNED,
  GENERATING,
  /** Waits for the owner. */
  REVIEW,
  APPROVED,
  /** Another picture for the same purpose was approved later. It can be approved again. */
  SUPERSEDED,
  REJECTED,
  FAILED,
  /** No photo of this cymbal shows it, and none is made up. */
  NOT_AVAILABLE
}
