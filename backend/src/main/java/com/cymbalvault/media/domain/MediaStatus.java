package com.cymbalvault.media.domain;

public enum MediaStatus {
  /** An upload was allowed, but nothing has been confirmed yet. */
  PENDING,
  /** The original is safe and its optimized versions are being made. */
  PROCESSING,
  READY,
  /** The original is safe, but it could not be optimized. */
  FAILED
}
