package com.cymbalvault.marketwatch.domain;

/** What the owner thinks of an offer now. Only the owner changes it. */
public enum ReviewState {
  NEW,
  SAVED,
  CONTACTED,
  PURCHASED,
  DISMISSED
}
