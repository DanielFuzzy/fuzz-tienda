package com.cymbalvault.gifts.domain;

/**
 * How many pieces are taken, counted from the claims at one moment.
 *
 * @param reserved held for a visitor and not expired, or confirmed by the owner
 */
public record Stock(int total, int reserved, int delivered) {

  public int available() {
    return Math.max(0, total - reserved - delivered);
  }
}
