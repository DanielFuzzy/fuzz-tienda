package com.cymbalvault.pricing.domain;

/** What a price stands for. They are never mixed silently. */
public enum PriceKind {
  /** Somebody paid it. */
  SOLD,
  /** Somebody wants it, which is not what somebody pays. */
  ASKED,
  /** What a new one costs in a shop. */
  NEW
}
