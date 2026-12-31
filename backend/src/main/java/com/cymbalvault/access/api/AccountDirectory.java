package com.cymbalvault.access.api;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Who an account belongs to, for modules that write to people. Nothing about how they sign in. */
public interface AccountDirectory {

  /**
   * @param email empty only for the owner until his email is set
   * @param language {@code es} or {@code en}
   */
  record Person(UUID id, String email, String name, String language, boolean admin) {}

  Optional<Person> person(UUID accountId);

  /** The owner first, then the other admins. */
  List<Person> admins();
}
