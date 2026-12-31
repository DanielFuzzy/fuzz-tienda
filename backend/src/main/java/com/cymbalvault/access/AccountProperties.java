package com.cymbalvault.access;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Optional settings of the accounts. Their emails are set up in {@code cymbal-vault.email}.
 *
 * @param googleClientId the public client ID of the Google application. Without it, nothing about
 *     Google shows and its address answers 404
 */
@ConfigurationProperties("cymbal-vault.accounts")
record AccountProperties(String googleClientId) {

  boolean googleEnabled() {
    return googleClientId != null
        && !googleClientId.isBlank()
        && !googleClientId.strip().equals("change-me");
  }
}
