package com.cymbalvault.email.api;

/**
 * The emails that the shop sends to people. Nothing goes out until a sender and the key of the
 * mail service are set: until then they are only logged.
 */
public interface ShopEmails {

  /**
   * Sends at once. Failures are logged, not thrown.
   *
   * @return whether it went out
   */
  boolean send(ShopEmail email);

  /**
   * Sends in the background once the current transaction has committed, or at once without one.
   * For answers that must not take longer when an email goes out, and for emails nobody waits for.
   */
  void sendSoon(ShopEmail email);

  /** Whether emails of this kind would go out now. */
  boolean on(ShopEmail.Kind kind);

  /** Where the shop hears about new orders, or empty while that isn't set. */
  String shopInbox();
}
