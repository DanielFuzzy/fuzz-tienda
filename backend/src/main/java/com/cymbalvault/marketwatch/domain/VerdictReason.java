package com.cymbalvault.marketwatch.domain;

/** Why the owner finds an offer a good deal, or not. Each reason speaks for one side only. */
public enum VerdictReason {
  GOOD_PRICE(true),
  WANTED_MODEL(true),
  RARE(true),
  GOOD_CONDITION(true),
  SELLS_WELL(true),
  TOO_EXPENSIVE(false),
  SHIPPING_TOO_HIGH(false),
  UNWANTED_MODEL(false),
  DAMAGED(false),
  HARD_TO_SELL(false),
  UNCLEAR_LISTING(false),
  /** Not the kind of thing the search was meant to find. */
  WRONG_ITEM(false);

  private final boolean good;

  VerdictReason(boolean good) {
    this.good = good;
  }

  public boolean speaksFor(boolean goodDeal) {
    return good == goodDeal;
  }
}
