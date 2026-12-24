package com.cymbalvault.shared.domain;

/** The referenced resource does not exist. */
public final class NotFoundException extends DomainException {

  public NotFoundException(String code, String message) {
    super(code, message);
  }
}
