package com.cymbalvault.access;

import java.security.Principal;
import java.util.UUID;

/**
 * Who a session belongs to. The name is what other modules record as the author of a change: the
 * owner keeps his old username, so that earlier records and new ones agree, everybody else is their
 * email.
 */
record SignedIn(UUID accountId, String name, Role role, boolean owner) implements Principal {

  @Override
  public String getName() {
    return name;
  }

  @Override
  public String toString() {
    return name;
  }
}
