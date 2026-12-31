package com.cymbalvault.marketwatch.domain;

/** A step of the owner on an offer. Nothing here buys, bids or registers anything. */
public enum DecisionAction {
  SAVE(ReviewState.SAVED),
  CONTACT(ReviewState.CONTACTED),
  /** Bought by the owner, outside the vault. */
  PURCHASE(ReviewState.PURCHASED),
  DISMISS(ReviewState.DISMISSED),
  /** Brings a dismissed or saved offer back to the new ones. */
  RESTORE(ReviewState.NEW);

  private final ReviewState leadsTo;

  DecisionAction(ReviewState leadsTo) {
    this.leadsTo = leadsTo;
  }

  public ReviewState leadsTo() {
    return leadsTo;
  }
}
