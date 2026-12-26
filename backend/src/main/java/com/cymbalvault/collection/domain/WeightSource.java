package com.cymbalvault.collection.domain;

/**
 * Where a weight comes from. A weight without a source was entered before this was asked, or the
 * owner did not say. It is not taken for measured.
 */
public enum WeightSource {
  /** Weighed by the owner. */
  MEASURED,
  /** From a catalogue, an advertisement or a similar cymbal. */
  ESTIMATED
}
