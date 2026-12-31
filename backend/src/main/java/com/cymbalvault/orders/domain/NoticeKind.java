package com.cymbalvault.orders.domain;

/** The emails about an order. Each goes out at most once for it. */
public enum NoticeKind {
  PLACED_PAID,
  PLACED_UNPAID,
  PAID_LATER,
  /** To the shop. */
  NEW_ORDER,
  SHIPPED,
  NOT_PAID,
  /** All of the money went back. */
  REFUNDED
}
