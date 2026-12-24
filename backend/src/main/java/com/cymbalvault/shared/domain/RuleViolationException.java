package com.cymbalvault.shared.domain;

/** The request is well formed but breaks a business rule. */
public final class RuleViolationException extends DomainException {

  public RuleViolationException(String code, String message) {
    super(code, message);
  }
}
