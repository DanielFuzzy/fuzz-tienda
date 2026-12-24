package com.cymbalvault.shared.domain;

/** The request clashes with the current state, such as a duplicate or a stale version. */
public final class ConflictException extends DomainException {

  public ConflictException(String code, String message) {
    super(code, message);
  }
}
