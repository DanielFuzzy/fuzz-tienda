package com.cymbalvault.shared.domain;

import java.net.URI;
import java.net.URISyntaxException;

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

  /** For text from elsewhere that nobody can be asked to shorten. Blank becomes null. */
  public static String shortened(String value, int maxLength) {
    if (value == null || value.isBlank()) {
      return null;
    }
    String text = value.strip();
    if (text.length() <= maxLength) {
      return text;
    }
    // Never half of a character that takes two places, such as an emoji.
    boolean splits = Character.isHighSurrogate(text.charAt(maxLength - 1));
    return text.substring(0, splits ? maxLength - 1 : maxLength);
  }

  /** The interface shows addresses as links, so nothing but a web page is allowed. */
  public static String webAddress(String value, String field) {
    String text = optional(value, field, 2000);
    if (text == null) {
      return null;
    }
    try {
      URI uri = new URI(text);
      if (("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
          && uri.getHost() != null) {
        return text;
      }
    } catch (URISyntaxException _) {
      // Reported below.
    }
    throw new RuleViolationException(
        "listing_url_invalid", field + " must start with https:// or http://");
  }
}
