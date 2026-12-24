package com.cymbalvault.identity.domain;

/** Lifecycle of a label. Retired is final. */
public enum QrStatus {
  AVAILABLE,
  ASSIGNED,
  LOST,
  RETIRED
}
