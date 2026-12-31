package com.cymbalvault.access;

import java.util.Locale;

/**
 * What a checked ID token of Google says about the person.
 *
 * @param subject Google's own, lasting id of the account
 * @param email lower case
 * @param emailVerified whether Google vouches for the email
 */
record GoogleIdentity(String subject, String email, boolean emailVerified, String name) {

  GoogleIdentity {
    email = email.strip().toLowerCase(Locale.ROOT);
  }
}
