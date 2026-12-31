package com.cymbalvault.access;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Optional settings of the accounts.
 *
 * @param googleClientId the public client ID of the Google application. Without it, nothing about
 *     Google shows and its address answers 404
 * @param mailFrom the sender of the emails that confirm an address, such as {@code Fuzz Tienda
 *     <cuentas@fuzztienda.com>}. Without it, or without the key of Resend, none are sent
 */
@ConfigurationProperties("cymbal-vault.accounts")
record AccountProperties(String googleClientId, String mailFrom) {

  boolean googleEnabled() {
    return isSet(googleClientId);
  }

  boolean mailEnabled() {
    return isSet(mailFrom);
  }

  private static boolean isSet(String value) {
    return value != null && !value.isBlank() && !value.strip().equals("change-me");
  }
}
