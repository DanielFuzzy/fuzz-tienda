package com.cymbalvault.aiingestion.domain;

public enum BatchStatus {
  /** Photos arrive and are sorted. */
  COLLECTING,
  /** The analyst is sorting them. */
  GROUPING,
  /** The groups are confirmed, and each is a draft. */
  SORTED,
  /** Every draft is registered or discarded. */
  FINISHED,
  DISCARDED
}
