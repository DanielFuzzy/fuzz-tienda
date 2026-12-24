package com.cymbalvault.identity.domain;

import com.cymbalvault.shared.domain.RuleViolationException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * The exact text a QR code contains. It is never trimmed or normalised: two codes are the same only
 * if every character is. Third-party text is data, and is never followed as an address.
 */
public record QrPayload(String text) {

  /** More than the largest QR code can hold. */
  private static final int MAX_LENGTH = 7_100;

  public QrPayload {
    if (text == null || text.isEmpty()) {
      throw new RuleViolationException("empty_payload", "The QR code contains no text");
    }
    if (text.length() > MAX_LENGTH || text.indexOf('\0') >= 0) {
      throw new RuleViolationException("unreadable_payload", "This is not text from a QR code");
    }
  }

  /** Fixed-length key for uniqueness and lookup, whatever the payload's length or characters. */
  public String lookupKey() {
    try {
      byte[] hash =
          MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(hash);
    } catch (NoSuchAlgorithmException impossible) {
      throw new IllegalStateException(impossible);
    }
  }
}
