package com.cymbalvault.shopping.domain;

/**
 * The two lists that every account has in the shop. Each cymbal is one of a kind, so it is in a list
 * once or not at all.
 */
public enum ShopList {
  /** Kept to look at again. Any cymbal on show, for sale or not. */
  FAVORITES(200),
  /** Meant to be bought. Paying comes later; for now the cart only collects. */
  CART(50);

  private final int longest;

  ShopList(int longest) {
    this.longest = longest;
  }

  /** More would only be a way to fill the database. */
  public int longest() {
    return longest;
  }
}
