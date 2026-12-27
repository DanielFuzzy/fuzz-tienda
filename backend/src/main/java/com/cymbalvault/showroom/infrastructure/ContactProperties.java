package com.cymbalvault.showroom.infrastructure;

import com.cymbalvault.showroom.application.ShopContact;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Both are optional. Something that can't work is left out, because a wrong number would send
 * visitors to a stranger, and a mistake here must not stop the vault.
 *
 * @param whatsapp an international number, with or without spaces and the leading plus
 * @param messenger the name of the Facebook page, or a link to it
 */
@ConfigurationProperties("cymbal-vault.contact")
record ContactProperties(String whatsapp, String messenger) {

  private static final Logger log = LoggerFactory.getLogger(ContactProperties.class);

  private static final String PLACEHOLDER = "change-me";
  private static final Pattern NUMBER = Pattern.compile("[1-9]\\d{9,14}");
  private static final Pattern PAGE =
      Pattern.compile(
          "(?:(?:https?://)?(?:www\\.)?(?:m\\.me|facebook\\.com|messenger\\.com/t)/)?([A-Za-z0-9.-]{3,80})/?");

  ShopContact contact() {
    return new ShopContact(number(), page());
  }

  private String number() {
    if (!isSet(whatsapp)) {
      return null;
    }
    String digits = whatsapp.replaceAll("[\\s().+-]", "").replaceFirst("^00", "");
    if (!NUMBER.matcher(digits).matches()) {
      log.warn("CYMBAL_CONTACT_WHATSAPP is not an international number, so WhatsApp stays hidden");
      return null;
    }
    return digits;
  }

  private String page() {
    if (!isSet(messenger)) {
      return null;
    }
    Matcher page = PAGE.matcher(messenger.strip());
    if (!page.matches()) {
      log.warn("CYMBAL_CONTACT_MESSENGER is not a Facebook page, so Messenger stays hidden");
      return null;
    }
    return page.group(1);
  }

  private static boolean isSet(String value) {
    return value != null && !value.isBlank() && !value.strip().equals(PLACEHOLDER);
  }
}
