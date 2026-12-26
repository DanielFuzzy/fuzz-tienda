package com.cymbalvault.aiingestion.domain;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Whose emails the vault reads: complete addresses such as {@code ana@example.com}, or everybody at
 * a domain, written {@code @ebay.com}. Subdomains are not included.
 */
public record ApprovedSenders(List<String> entries) {

  private static final Pattern PLAIN = Pattern.compile("[^\\s<>@\",;]+@[^\\s<>@\",;]+");
  private static final Pattern WITH_NAME = Pattern.compile("[^<>]*<([^<>]+)>");

  public ApprovedSenders {
    entries =
        entries.stream()
            .map(entry -> entry.strip().toLowerCase(Locale.ROOT))
            .filter(entry -> entry.matches("[^\\s<>@]*@[^\\s<>@]+"))
            .distinct()
            .toList();
  }

  public boolean isEmpty() {
    return entries.isEmpty();
  }

  public boolean include(String address) {
    return entries.contains(address) || entries.contains(address.substring(address.indexOf('@')));
  }

  /**
   * The address in a "From" line, in lower case. Empty when it is not exactly one, because a name
   * can be made to look like another address.
   */
  public static Optional<String> addressIn(String from) {
    String text = from == null ? "" : from.strip();
    Matcher named = WITH_NAME.matcher(text);
    String address = named.matches() ? named.group(1).strip() : text;
    return PLAIN.matcher(address).matches()
        ? Optional.of(address.toLowerCase(Locale.ROOT))
        : Optional.empty();
  }
}
