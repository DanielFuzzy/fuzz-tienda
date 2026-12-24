package com.cymbalvault.identity.domain;

/** The public address of this vault, which generated labels point to. */
public record VaultAddress(String origin) {

  public QrPayload labelPayload(PublicCode code) {
    return new QrPayload(labelPrefix() + code.value());
  }

  /** Whether a payload claims to be one of our own labels. */
  public boolean covers(QrPayload payload) {
    return payload.text().regionMatches(true, 0, labelPrefix(), 0, labelPrefix().length());
  }

  private String labelPrefix() {
    return origin + "/q/";
  }
}
