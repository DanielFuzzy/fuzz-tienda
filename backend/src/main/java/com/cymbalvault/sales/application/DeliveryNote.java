package com.cymbalvault.sales.application;

import com.cymbalvault.acquisition.api.CymbalDeliveries.Expected;
import com.cymbalvault.sales.domain.ListingContent;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * The line that tells buyers that the owner does not have the cymbal yet. It names days and not how
 * many are left, because nobody updates a published text every morning.
 */
final class DeliveryNote {

  private static final String ENGLISH = "Not here yet: ";
  private static final String SPANISH = "Aún no lo tengo: ";

  private DeliveryNote() {}

  /**
   * @param expected null when the cymbal is here
   */
  static boolean isCurrent(String description, Expected expected) {
    List<String> found = lines(description).stream().filter(DeliveryNote::isNote).toList();
    return expected == null
        ? found.isEmpty()
        : found.size() == 1
            && (found.getFirst().strip().equals(write(expected, Locale.ENGLISH))
                || found.getFirst().strip().equals(write(expected, Locale.of("es"))));
  }

  /** Puts the line first, or takes it away. Everything else the owner wrote stays. */
  static String renew(String description, Expected expected, Locale language) {
    String rest =
        lines(description).stream()
            .filter(line -> !isNote(line))
            .collect(Collectors.joining("\n"))
            .strip();
    if (expected == null) {
      return rest;
    }
    String text = (write(expected, language) + "\n\n" + rest).strip();
    return text.length() <= ListingContent.LONGEST_DESCRIPTION
        ? text
        : text.substring(0, ListingContent.LONGEST_DESCRIPTION);
  }

  private static String write(Expected expected, Locale language) {
    boolean spanish = language.getLanguage().equals("es");
    if (expected.by() == null) {
      return spanish ? SPANISH + "viene en camino." : ENGLISH + "it is on its way to me.";
    }
    String by = day(expected.by(), spanish);
    if (expected.from() == null) {
      return spanish
          ? SPANISH + "espero recibirlo el " + by + "."
          : ENGLISH + "I expect it on " + by + ".";
    }
    String from = day(expected.from(), spanish);
    return spanish
        ? SPANISH + "espero recibirlo entre el " + from + " y el " + by + "."
        : ENGLISH + "I expect it between " + from + " and " + by + ".";
  }

  private static String day(LocalDate day, boolean spanish) {
    return DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)
        .withLocale(spanish ? Locale.of("es") : Locale.US)
        .format(day);
  }

  private static boolean isNote(String line) {
    String text = line.strip();
    return text.startsWith(ENGLISH.strip()) || text.startsWith(SPANISH.strip());
  }

  private static List<String> lines(String description) {
    return description == null ? List.of() : description.lines().toList();
  }
}
