package com.cymbalvault.shared.domain;

/** Base of the expected business failures. The code is stable and safe to expose to clients. */
public abstract sealed class DomainException extends RuntimeException
    permits RuleViolationException, NotFoundException, ConflictException {

  private final String code;

  protected DomainException(String code, String message) {
    super(message);
    this.code = code;
  }

  public String code() {
    return code;
  }
}
