package com.cymbalvault.shared.domain;

/** Normalisation rules for free text entered by the owner. */
public final class Text {

  private Text() {}

  /** Trims the value, turns blank into null and enforces the maximum length. */
  public static String optional(String value, String field, int maxLength) {
    if (value == null || value.isBlank()) {
      return null;
    }
    String trimmed = value.strip();
    if (trimmed.length() > maxLength) {
      throw new RuleViolationException(
          "text_too_long", field + " must be at most " + maxLength + " characters");
    }
    return trimmed;
  }

  public static String required(String value, String field, int maxLength) {
    String text = optional(value, field, maxLength);
    if (text == null) {
      throw new RuleViolationException("text_required", field + " is required");
    }
    return text;
  }
}
