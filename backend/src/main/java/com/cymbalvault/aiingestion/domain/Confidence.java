package com.cymbalvault.aiingestion.domain;

/** How sure the analysis says it is. */
public enum Confidence {
  /** Written or clearly visible in the evidence. */
  HIGH,
  MEDIUM,
  /** A guess worth checking. */
  LOW
}
