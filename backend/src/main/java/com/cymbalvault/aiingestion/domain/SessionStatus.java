package com.cymbalvault.aiingestion.domain;

public enum SessionStatus {
  /** Collecting files. Also after a failed analysis. */
  OPEN,
  ANALYZING,
  ANALYZED,
  CONFIRMED,
  DISCARDED
}
