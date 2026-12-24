package com.cymbalvault.identity.domain;

import com.cymbalvault.shared.domain.RuleViolationException;
import java.security.SecureRandom;
import java.util.regex.Pattern;

/** Opaque identifier in the address of a generated label. It reveals no internal id. */
public record PublicCode(String value) {

  /** Without i, l, o and u, so that a code can be read out and typed. */
  private static final String ALPHABET = "0123456789abcdefghjkmnpqrstvwxyz";

  private static final int LENGTH = 16;
  private static final Pattern FORMAT = Pattern.compile("[" + ALPHABET + "]{" + LENGTH + "}");
  private static final SecureRandom RANDOM = new SecureRandom();

  public PublicCode {
    if (value == null || !FORMAT.matcher(value).matches()) {
      throw new RuleViolationException("invalid_public_code", "This is not a valid label code");
    }
  }

  /** 80 random bits, so codes can be neither guessed nor enumerated. */
  public static PublicCode random() {
    StringBuilder code = new StringBuilder(LENGTH);
    for (int i = 0; i < LENGTH; i++) {
      code.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
    }
    return new PublicCode(code.toString());
  }
}
