package com.cymbalvault.aiingestion.infrastructure;

import com.cymbalvault.aiingestion.domain.ApprovedSenders;
import java.net.URI;
import java.util.Base64;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The account with Resend, which receives emails for the vault. Everything is optional: unless all
 * of it is there, the vault receives none.
 *
 * @param webhookSecret proves that an announcement comes from Resend
 * @param address where the owner forwards emails to
 * @param approvedSenders whose emails are read
 * @param url only for tests, which talk to a stand-in
 */
@ConfigurationProperties("cymbal-vault.mail")
record MailProperties(
    String apiKey,
    String webhookSecret,
    String address,
    List<String> approvedSenders,
    @DefaultValue("https://api.resend.com") URI url) {

  private static final String PLACEHOLDER = "change-me";
  private static final String SECRET_PREFIX = "whsec_";

  MailProperties {
    approvedSenders = approvedSenders == null ? List.of() : List.copyOf(approvedSenders);
  }

  boolean complete() {
    return isSet(apiKey) && isSet(address) && secret().length > 0 && !approved().isEmpty();
  }

  ApprovedSenders approved() {
    return new ApprovedSenders(approvedSenders);
  }

  /** Empty when it is missing or not a secret from Resend. */
  byte[] secret() {
    if (webhookSecret == null || !webhookSecret.strip().startsWith(SECRET_PREFIX)) {
      return new byte[0];
    }
    try {
      return Base64.getDecoder().decode(webhookSecret.strip().substring(SECRET_PREFIX.length()));
    } catch (IllegalArgumentException _) {
      return new byte[0];
    }
  }

  private static boolean isSet(String value) {
    return value != null && !value.isBlank() && !value.strip().equals(PLACEHOLDER);
  }

  @Override
  public String toString() {
    return "MailProperties[complete=" + complete() + "]";
  }
}
