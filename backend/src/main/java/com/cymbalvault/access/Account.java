package com.cymbalvault.access;

import java.time.Instant;
import java.util.UUID;

/**
 * One person who can sign in.
 *
 * @param email lower case, empty only for the owner until his email is set
 * @param passwordHash bcrypt, empty for accounts that use Google only and for the owner, whose hash
 *     stays in the settings
 * @param sessionVersion raised to end every session of the account
 */
record Account(
    UUID id,
    String email,
    boolean emailVerified,
    String displayName,
    String passwordHash,
    String googleSubject,
    Role role,
    boolean owner,
    String language,
    int sessionVersion,
    Instant createdAt,
    Instant lastSignInAt,
    boolean disabled) {

  boolean isAdmin() {
    return role == Role.ADMIN;
  }

  boolean hasPassword() {
    return passwordHash != null && !passwordHash.isBlank();
  }

  boolean hasGoogle() {
    return googleSubject != null;
  }

  /** Keeps the hash out of logs. */
  @Override
  public String toString() {
    return "Account[id=" + id + ", role=" + role + ", owner=" + owner + "]";
  }
}
