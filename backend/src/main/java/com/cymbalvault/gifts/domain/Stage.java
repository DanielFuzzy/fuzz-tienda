package com.cymbalvault.gifts.domain;

/** How a campaign stands. It follows from the owner's decision, the time and the stock. */
public enum Stage {
  DRAFT,
  SCHEDULED,
  /** The only one in which visitors can find it. */
  ACTIVE,
  PAUSED,
  EXHAUSTED,
  EXPIRED
}
