package com.cymbalvault.access.api;

import java.util.Optional;
import java.util.UUID;

/** How to reach the person behind an account, for modules that write to them. */
public interface AccountContacts {

  /**
   * @param email null only for an owner who hasn't set one
   * @param language {@code es} or {@code en}
   */
  record Contact(String email, String name, String language, boolean admin) {}

  /** Empty when the account is gone. */
  Optional<Contact> of(UUID accountId);
}
