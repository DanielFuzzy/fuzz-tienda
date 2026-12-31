package com.cymbalvault.email.application;

import com.cymbalvault.email.api.ShopEmail;
import java.util.Optional;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Who sends the emails of the shop. All are optional: without a sender, emails of its kind are only
 * logged.
 *
 * @param accountFrom the sender of the emails about accounts, such as {@code Fuzz Tienda
 *     <cuentas@fuzztienda.com>}
 * @param orderFrom the sender of the emails about orders; without it, the sender of the accounts
 * @param replyTo where answers to every email go; without it, to the sender
 * @param shopInbox where the shop hears about new orders
 * @param logContent whether an email that isn't sent is written to the log in full, links included.
 *     Only for development
 */
@ConfigurationProperties("cymbal-vault.email")
public record EmailProperties(
    String accountFrom, String orderFrom, String replyTo, String shopInbox, boolean logContent) {

  Optional<String> from(ShopEmail.Kind kind) {
    Optional<String> account = set(accountFrom);
    return kind == ShopEmail.Kind.ORDER ? set(orderFrom).or(() -> account) : account;
  }

  String replyAddress() {
    return set(replyTo).orElse("");
  }

  String shopAddress() {
    return set(shopInbox).orElse("");
  }

  private static Optional<String> set(String value) {
    return value == null || value.isBlank() || value.strip().equals("change-me")
        ? Optional.empty()
        : Optional.of(value.strip());
  }
}
