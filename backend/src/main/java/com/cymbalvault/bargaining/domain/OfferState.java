package com.cymbalvault.bargaining.domain;

/** Where an offer stands. Only the first two wait for somebody. */
public enum OfferState {
  /** Sent by the client, waiting for the shop. */
  PENDING,
  /** The shop answered with a price of its own, waiting for the client. */
  COUNTERED,
  /** Both agree on a price, which holds for a while. */
  ACCEPTED,
  /** The shop said no. */
  DECLINED,
  /** The client took it back, or said no to the shop's price. */
  WITHDRAWN,
  /** Nobody answered in time. */
  EXPIRED,
  /** The agreed price was not used in time. */
  LAPSED,
  /** The client has paid the agreed price. */
  BOUGHT;

  public boolean open() {
    return this == PENDING || this == COUNTERED;
  }
}
