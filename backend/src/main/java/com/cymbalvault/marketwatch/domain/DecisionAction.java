package com.cymbalvault.marketwatch.domain;

/** A step of the owner on an offer. Nothing here buys, bids or registers anything. */
public enum DecisionAction {
  SAVE(ReviewState.SAVED),
  CONTACT(ReviewState.CONTACTED),
  /** Bought by the owner, outside the vault. */
  PURCHASE(ReviewState.PURCHASED),
  DISMISS(ReviewState.DISMISSED),
  /** Brings a dismissed or saved offer back to the new ones. */
  RESTORE(ReviewState.NEW),
  /** Judged a good deal. Comes only with a {@link Verdict}, as does the next one. */
  GOOD_DEAL(ReviewState.SAVED),
  NOT_A_DEAL(ReviewState.DISMISSED),
  /** The owner sent an offer on the marketplace. Comes only with a {@link Proposal}. */
  OFFER_SENT(ReviewState.CONTACTED),
  OFFER_ACCEPTED(ReviewState.CONTACTED),
  OFFER_DECLINED(ReviewState.CONTACTED),
  /** Noted by mistake: it was never sent. */
  OFFER_WITHDRAWN(ReviewState.SAVED);

  private final ReviewState leadsTo;

  DecisionAction(ReviewState leadsTo) {
    this.leadsTo = leadsTo;
  }

  public boolean isVerdict() {
    return this == GOOD_DEAL || this == NOT_A_DEAL;
  }

  public boolean isAboutProposal() {
    return this == OFFER_SENT
        || this == OFFER_ACCEPTED
        || this == OFFER_DECLINED
        || this == OFFER_WITHDRAWN;
  }

  public ReviewState leadsTo() {
    return leadsTo;
  }
}
