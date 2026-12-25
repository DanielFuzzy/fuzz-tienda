package com.cymbalvault.studio.infrastructure;

import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The service from the folder "cutout". Optional: without it, no photos can be cut out.
 *
 * @param url its address in the private network
 * @param token the secret both sides know
 */
@ConfigurationProperties("cymbal-vault.cut-out")
record CutOutProperties(URI url, String token) {

  CutOutProperties {
    url = url == null || url.toString().isBlank() ? null : url;
  }

  boolean complete() {
    return url != null && token != null && !token.isBlank() && !token.strip().equals("change-me");
  }

  @Override
  public String toString() {
    return "CutOutProperties[url=" + url + "]";
  }
}
