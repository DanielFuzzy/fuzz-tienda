package com.cymbalvault.access;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.Locale;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * The owner, who is tied to the settings so that no data can lock him out. Without a password hash
 * the application starts, so that it can be deployed before the owner sets one, but he can only
 * sign in with Google at his email.
 *
 * @param username the old name to sign in with, which still works
 * @param email optional. Lets him sign in with it, and with Google at it
 */
@Validated
@ConfigurationProperties("cymbal-vault.owner")
record OwnerProperties(
    @NotBlank String username,
    @NotNull
        @Pattern(
            regexp = "|change-me|\\$2[aby]\\$\\d{2}\\$[./A-Za-z0-9]{53}",
            message = "must be a bcrypt hash")
        String passwordHash,
    @Email String email) {

  boolean hasPassword() {
    return passwordHash.startsWith("$");
  }

  boolean hasEmail() {
    return email != null && !email.isBlank();
  }

  /** Lower case, or null. */
  String normalizedEmail() {
    return hasEmail() ? email.strip().toLowerCase(Locale.ROOT) : null;
  }

  /** Keeps the hash out of logs and error messages. */
  @Override
  public String toString() {
    return "OwnerProperties[username=" + username + "]";
  }
}
