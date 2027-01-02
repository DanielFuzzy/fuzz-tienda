package com.cymbalvault.marketwatch.domain;

import com.cymbalvault.shared.domain.RuleViolationException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The owner's own words that a title must not have, such as "B8" or "China set". Whole words in any
 * case, with or without a plural s, so "K" never hits "Kick".
 */
public record LeftOut(List<String> words) {

  public static final LeftOut NOTHING = new LeftOut(List.of());

  private static final int MOST = 30;
  private static final int LONGEST = 40;
  private static final Pattern WORD = Pattern.compile(".*[\\p{L}\\p{N}].*");

  public LeftOut {
    List<String> kept = new ArrayList<>();
    for (String each : words == null ? List.<String>of() : words) {
      String word = each == null ? "" : each.strip().replaceAll("\\s+", " ");
      if (word.isEmpty() || kept.stream().anyMatch(word::equalsIgnoreCase)) {
        continue;
      }
      if (word.length() > LONGEST || !WORD.matcher(word).matches()) {
        throw new RuleViolationException(
            "scout_left_out_word", "Each word to leave out needs letters or digits, 40 at most");
      }
      kept.add(word);
    }
    if (kept.size() > MOST) {
      throw new RuleViolationException(
          "scout_left_out_many", "A search can leave out 30 words at most");
    }
    words = List.copyOf(kept);
  }

  /** One word on each line, as it is stored. */
  public static LeftOut read(String lines) {
    return lines == null || lines.isBlank() ? NOTHING : new LeftOut(lines.lines().toList());
  }

  public String write() {
    return String.join("\n", words);
  }

  /** The first of the words that the text has. */
  public Optional<String> in(String text) {
    return text == null
        ? Optional.empty()
        : words.stream().filter(word -> pattern(word).matcher(text).find()).findFirst();
  }

  private static Pattern pattern(String word) {
    String parts =
        Stream.of(word.split("[\\s-]+"))
            .filter(part -> !part.isEmpty())
            .map(Pattern::quote)
            .collect(Collectors.joining("[\\s-]+"));
    return Pattern.compile(
        "(?<![\\p{L}\\p{N}])" + parts + "(?:s|es)?(?![\\p{L}\\p{N}])",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
  }
}
