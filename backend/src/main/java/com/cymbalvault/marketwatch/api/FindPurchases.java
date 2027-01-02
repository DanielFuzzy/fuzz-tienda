package com.cymbalvault.marketwatch.api;

import java.util.UUID;

/** Lets another module say that the owner has bought a find. */
public interface FindPurchases {

  /** Marks the find as purchased, if it isn't yet. Unknown finds are refused. */
  void bought(UUID offerId);
}
