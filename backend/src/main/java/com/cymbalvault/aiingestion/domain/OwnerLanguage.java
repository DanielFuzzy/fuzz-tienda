package com.cymbalvault.aiingestion.domain;

import java.util.Locale;

/** The languages of the interface. */
public enum OwnerLanguage {
  ENGLISH,
  SPANISH;

  public static OwnerLanguage of(Locale locale) {
    return locale.getLanguage().equals("es") ? SPANISH : ENGLISH;
  }
}
