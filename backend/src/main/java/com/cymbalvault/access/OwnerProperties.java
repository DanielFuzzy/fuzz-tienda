package com.cymbalvault.access;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Credentials of the single owner account. Without a password hash the application starts, so that
 * it can be deployed before the owner sets one, but nobody can sign in.
 */
@Validated
@ConfigurationProperties("cymbal-vault.owner")
record OwnerProperties(
    @NotBlank String username,
    @NotNull
        @Pattern(
            regexp = "|change-me|\\$2[aby]\\$\\d{2}\\$[./A-Za-z0-9]{53}",
            message = "must be a bcrypt hash")
        String passwordHash) {

  boolean hasPassword() {
    return passwordHash.startsWith("$");
  }

  /** Keeps the hash out of logs and error messages. */
  @Override
  public String toString() {
    return "OwnerProperties[username=" + username + "]";
  }
}
