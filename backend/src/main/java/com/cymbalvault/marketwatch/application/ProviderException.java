package com.cymbalvault.marketwatch.application;

import java.time.Duration;

/**
 * A provider refused or could not be reached. The message is our own sentence, never text of the
 * provider, so that no key or stranger's text ends up in a log or on a page.
 */
public class ProviderException extends RuntimeException {

  public enum Kind {
    /** Too many calls. Passes. */
    RATE_LIMITED,
    /** Down or not answering. Passes. */
    UNAVAILABLE,
    /** The keys don't work, or the account may not use this. Doesn't pass by itself. */
    UNAUTHORIZED,
    /** The provider doesn't accept the request. Doesn't pass by itself. */
    REJECTED
  }

  private final Kind kind;
  private final String code;
  private final Duration retryAfter;
  private final int calls;

  public ProviderException(Kind kind, String code, String message, Duration retryAfter, int calls) {
    super(message);
    this.kind = kind;
    this.code = code;
    this.retryAfter = retryAfter;
    this.calls = calls;
  }

  public Kind kind() {
    return kind;
  }

  public String code() {
    return code;
  }

  /** Null when the provider didn't say. */
  public Duration retryAfter() {
    return retryAfter;
  }

  /** How many calls were made before it failed. */
  public int calls() {
    return calls;
  }

  public boolean passes() {
    return kind == Kind.RATE_LIMITED || kind == Kind.UNAVAILABLE;
  }
}
