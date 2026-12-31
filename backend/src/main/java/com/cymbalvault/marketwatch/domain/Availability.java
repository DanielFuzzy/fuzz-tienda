package com.cymbalvault.marketwatch.domain;

public enum Availability {
  AVAILABLE,
  /** Sold, ended or removed by the seller. */
  ENDED,
  /** The provider was not asked again, or could not say. */
  UNKNOWN
}
