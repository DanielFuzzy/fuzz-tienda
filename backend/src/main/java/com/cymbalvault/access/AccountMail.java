package com.cymbalvault.access;

/** Sends the emails of the accounts. */
interface AccountMail {

  /**
   * Sends the link that confirms an address. Failures are logged, not thrown: the person can ask
   * for another link.
   *
   * @return whether it went out
   */
  boolean sendConfirmation(String to, String name, String language, String link);
}
