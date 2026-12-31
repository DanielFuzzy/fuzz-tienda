package com.cymbalvault.marketwatch.domain;

public enum ExecutionStatus {
  QUEUED,
  RUNNING,
  /** Failed for a reason that may pass, and waits for another attempt. */
  RETRYING,
  SUCCEEDED,
  /** Stopped early, for example at the daily limit of calls, but kept what it found. */
  PARTIAL,
  FAILED,
  /** Not started, because the subscription was paused or its provider is off. */
  SKIPPED,
  /** Paused while it ran. What it found until then is kept. */
  CANCELLED;

  public boolean open() {
    return this == QUEUED || this == RUNNING || this == RETRYING;
  }
}
