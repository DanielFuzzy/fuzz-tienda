package com.cymbalvault.email.application;

/** The mail service that carries emails out. */
public interface Outgoing {

  /** Whether its key is set. */
  boolean on();

  /**
   * Hands the email over. Failures are logged, not thrown.
   *
   * @param replyTo where answers go, or empty
   * @return whether the service took it
   */
  boolean deliver(String from, String to, String replyTo, Rendered email);
}
