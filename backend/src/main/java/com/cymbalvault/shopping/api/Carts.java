package com.cymbalvault.shopping.api;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** What people have in their carts, for the module that sells it. */
public interface Carts {

  /** The cymbals in the cart of an account, the latest first. */
  List<UUID> of(UUID accountId);

  /** Takes only these out. Whatever was added since stays. */
  void remove(UUID accountId, Collection<UUID> cymbalIds);
}
