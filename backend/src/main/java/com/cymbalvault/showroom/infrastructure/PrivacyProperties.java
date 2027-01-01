package com.cymbalvault.showroom.infrastructure;

import com.cymbalvault.showroom.application.ShopPrivacy;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** The privacy notice stays hidden until all three are set. A mistake must not stop the vault. */
@ConfigurationProperties("cymbal-vault.privacy")
record PrivacyProperties(String name, String address, String email) {

  private static final Logger log = LoggerFactory.getLogger(PrivacyProperties.class);

  private static final String PLACEHOLDER = "change-me";
  private static final Pattern EMAIL = Pattern.compile("[^\\s@<>\"]+@[^\\s@<>\"]+\\.[^\\s@<>\"]+");

  ShopPrivacy privacy() {
    boolean named = isSet(name);
    boolean placed = isSet(address);
    boolean reachable = isSet(email) && EMAIL.matcher(email.strip()).matches();
    if (named && placed && reachable) {
      return new ShopPrivacy(name.strip(), address.strip(), email.strip());
    }
    if (named || placed || isSet(email)) {
      log.warn(
          "The privacy notice stays hidden: it needs CYMBAL_PRIVACY_NAME, CYMBAL_PRIVACY_ADDRESS"
              + " and a valid CYMBAL_PRIVACY_EMAIL");
    }
    return ShopPrivacy.UNKNOWN;
  }

  private static boolean isSet(String value) {
    return value != null && !value.isBlank() && !value.strip().equals(PLACEHOLDER);
  }
}
