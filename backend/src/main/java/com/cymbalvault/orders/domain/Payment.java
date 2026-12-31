package com.cymbalvault.orders.domain;

/** How the payment of an order stands. Only Stripe's signed word moves it on. */
public enum Payment {
  /** Stored, but the payment page isn't known yet. */
  STARTING,
  /** The customer can pay. */
  OPEN,
  /** The customer is done, but the money is still on its way, as with a payment in cash. */
  PROCESSING,
  PAID,
  FAILED,
  /** The time ran out, or the customer started again. */
  EXPIRED;

  public boolean payable() {
    return this == STARTING || this == OPEN;
  }

  /** Whether it can still turn into a payment, so that the cymbals are kept for it. */
  public boolean undecided() {
    return payable() || this == PROCESSING;
  }
}
