package com.cymbalvault.imports.domain;

/** What happens to a purchase, in this order. Each one is a fact that the owner has confirmed. */
public enum ImportStep {
  /** Paid on eBay, with the address in Laredo. */
  BOUGHT,
  /** The seller has sent it. */
  SHIPPED,
  /** Estafeta says that it has the package. */
  IN_LAREDO,
  /** Estafeta has checked it and says what there is to pay. */
  CHARGED,
  /** The owner has paid Estafeta, which then clears customs. */
  PAID,
  /** Across the border, with a tracking number of Estafeta. */
  IN_MEXICO,
  DELIVERED,
  /** The cymbal is in the vault, with what it really cost. */
  REGISTERED;

  /** Null after the last one. */
  public ImportStep next() {
    return this == REGISTERED ? null : values()[ordinal() + 1];
  }
}
