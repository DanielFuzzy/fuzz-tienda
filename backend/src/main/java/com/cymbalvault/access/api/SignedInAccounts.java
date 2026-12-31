package com.cymbalvault.access.api;

import java.security.Principal;
import java.util.Optional;
import java.util.UUID;

/** Which account a request was made with, for modules that keep something for each person. */
public interface SignedInAccounts {

  /** Empty for a request without a session. */
  Optional<UUID> idOf(Principal principal);
}
