package com.cymbalvault.sales.infrastructure.zaplister;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** The little of RFC 4180 that is needed here. */
final class Csv {

  private Csv() {}

  /** The separator that the first line uses most. */
  static char separatorOf(String text) {
    char best = ',';
    for (char each : new char[] {';', '\t'}) {
      if (firstLine(text, each).size() > firstLine(text, best).size()) {
        best = each;
      }
    }
    return best;
  }

  static List<String> firstLine(String text, char separator) {
    List<String> values = new ArrayList<>();
    StringBuilder value = new StringBuilder();
    boolean quoted = false;
    for (int i = 0; i < text.length(); i++) {
      char next = text.charAt(i);
      if (next == '"') {
        if (quoted && i + 1 < text.length() && text.charAt(i + 1) == '"') {
          value.append(next);
          i++;
        } else {
          quoted = !quoted;
        }
      } else if (!quoted && next == separator) {
        values.add(value.toString());
        value.setLength(0);
      } else if (!quoted && (next == '\n' || next == '\r')) {
        break;
      } else {
        value.append(next);
      }
    }
    values.add(value.toString());
    return values;
  }

  static void line(StringBuilder text, List<String> values, char separator) {
    text.append(
            values.stream()
                .map(value -> quote(value, separator))
                .collect(Collectors.joining(String.valueOf(separator))))
        .append("\r\n");
  }

  private static String quote(String value, char separator) {
    boolean plain =
        value.indexOf(separator) < 0
            && value.indexOf('"') < 0
            && value.indexOf('\n') < 0
            && value.indexOf('\r') < 0
            && value.equals(value.strip());
    return plain ? value : '"' + value.replace("\"", "\"\"") + '"';
  }
}
