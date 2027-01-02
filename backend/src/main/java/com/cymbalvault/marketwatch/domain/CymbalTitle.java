package com.cymbalvault.marketwatch.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Reads the diameter and the type of a cymbal from words such as the title of a listing or the size
 * of a search. Text of strangers: it is only read, and anything unclear gives nothing, so that the
 * owner is asked instead.
 *
 * @param diameterInches null when no size or several different sizes are named
 * @param type a name of the collection's cymbal types, such as RIDE, or null
 * @param single for hi-hats: true when only a top or a bottom is sold, not the pair
 */
public record CymbalTitle(BigDecimal diameterInches, String type, boolean single) {

  public static final CymbalTitle NOTHING = new CymbalTitle(null, null, false);

  private static final BigDecimal SMALLEST = new BigDecimal("6");
  private static final BigDecimal LARGEST = new BigDecimal("30");
  private static final BigDecimal CM_PER_INCH = new BigDecimal("2.54");

  private static final String NUMBER = "(?<![\\d.])(\\d{1,2}(?:[.,]5)?)";

  /** 20", 20'', 20 in, 20-inch, 20 inches, 20in. */
  private static final Pattern INCHES =
      Pattern.compile(
          NUMBER + "\\s*-?\\s*(?:\"|”|″|''|inch(?:es)?\\b|in\\b\\.?|pulgadas?\\b|pulg\\b\\.?)",
          Pattern.CASE_INSENSITIVE);

  private static final Pattern CENTIMETRES =
      Pattern.compile("(?<![\\d.])(\\d{2})\\s*cm\\b", Pattern.CASE_INSENSITIVE);

  /** The order matters: a crash ride is no crash, and "ride with a big bell" is a ride. */
  private static final List<Kind> KINDS =
      List.of(
          new Kind("HI_HAT", "hi[- ]?hats?|hihats?|hats|hh"),
          new Kind("CRASH_RIDE", "crash[ /-]?ride|ride[ /-]?crash"),
          new Kind("CHINA", "china|chinese"),
          new Kind("SPLASH", "splash"),
          new Kind("RIDE", "ride"),
          new Kind("CRASH", "crash"),
          new Kind("EFFECTS", "stack|trash|fx|effects?|o-?zone"),
          new Kind("BELL", "bell"),
          new Kind("GONG", "gong"));

  private static final String ANY_KIND = String.join("|", KINDS.stream().map(Kind::words).toList());

  private static final Pattern TYPE_WORDS =
      Pattern.compile("\\b(" + ANY_KIND + ")\\b", Pattern.CASE_INSENSITIVE);

  /** A bare number of up to two digits, up to three words before a type: "Zildjian A 18 Crash". */
  private static final Pattern BEFORE_TYPE =
      Pattern.compile(
          NUMBER + "(?:\\s+[\\p{L}-]+){0,3}?\\s+(?:" + ANY_KIND + ")\\b", Pattern.CASE_INSENSITIVE);

  /** Just after a type: "Dark Crash 18". */
  private static final Pattern AFTER_TYPE =
      Pattern.compile(
          "\\b(?:" + ANY_KIND + ")\\s+" + NUMBER + "(?![\\d.,])", Pattern.CASE_INSENSITIVE);

  private static final Pattern BARE =
      Pattern.compile("^\\s*" + NUMBER + "\\s*$", Pattern.CASE_INSENSITIVE);

  private static final Pattern ONE_OF_A_PAIR =
      Pattern.compile("\\b(top|bottom|single)\\b", Pattern.CASE_INSENSITIVE);
  private static final Pattern PAIR = Pattern.compile("\\bpair\\b", Pattern.CASE_INSENSITIVE);

  /** Where the big makers of cymbals produce, as titles write it. */
  private static final Map<String, String> COUNTRIES =
      Map.of(
          "US", "(?:the\\s+)?(?:u\\.?s\\.?a?\\b\\.?|united\\s+states|america)",
          "CA", "canada",
          "TR", "turkey|türkiye|turkiye|turquía|turquia",
          "CN", "china",
          "DE", "germany|alemania",
          "CH", "switzerland|suiza",
          "IT", "italy|italia",
          "TW", "taiwan",
          "JP", "japan|japón|japon");

  private static final Map<String, Pattern> MADE_IN =
      COUNTRIES.entrySet().stream()
          .collect(
              Collectors.toMap(
                  Map.Entry::getKey,
                  country ->
                      Pattern.compile(
                          "\\b(?:made|hecho|fabricado)\\s+(?:in|en)\\s+(?:"
                              + country.getValue()
                              + ")(?![\\p{L}])",
                          Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)));

  private static final Pattern NOT_MADE =
      Pattern.compile(
          "\\b(?:not|no|never)\\s+(?:made|hecho|fabricado)\\b", Pattern.CASE_INSENSITIVE);

  private record Kind(String type, String words) {

    boolean names(String word) {
      return word.toLowerCase(Locale.ROOT).matches(words);
    }
  }

  /** Reads what the words say. A bare number counts only where {@code bare} is true. */
  public static CymbalTitle read(String text, boolean bare) {
    if (text == null || text.isBlank()) {
      return NOTHING;
    }
    String type = type(withoutOrigin(text));
    boolean single =
        "HI_HAT".equals(type) && ONE_OF_A_PAIR.matcher(text).find() && !PAIR.matcher(text).find();
    return new CymbalTitle(diameter(text, bare), type, single);
  }

  public static CymbalTitle read(String text) {
    return read(text, false);
  }

  /**
   * The country that the text names as the one of manufacture, such as US for "Made in USA". Null
   * when it names none or several. Where the item is, or a brand alone, says nothing about it.
   */
  public static String madeIn(String text) {
    if (text == null || NOT_MADE.matcher(text).find()) {
      return null;
    }
    List<String> named =
        MADE_IN.entrySet().stream()
            .filter(country -> country.getValue().matcher(text).find())
            .map(Map.Entry::getKey)
            .toList();
    return named.size() == 1 ? named.getFirst() : null;
  }

  /** "Made in China" says nothing about the type. */
  private static String withoutOrigin(String text) {
    String left = text;
    for (Pattern origin : MADE_IN.values()) {
      left = origin.matcher(left).replaceAll(" ");
    }
    return left;
  }

  /** What is missing here taken from the other, such as the size of the search. */
  public CymbalTitle or(CymbalTitle other) {
    return new CymbalTitle(
        diameterInches != null ? diameterInches : other.diameterInches,
        type != null ? type : other.type,
        type != null ? single : other.single);
  }

  private static String type(String text) {
    Matcher words = TYPE_WORDS.matcher(text);
    String best = null;
    int rank = Integer.MAX_VALUE;
    while (words.find()) {
      for (int i = 0; i < KINDS.size(); i++) {
        if (i < rank && KINDS.get(i).names(words.group(1).replaceAll("\\s+", " "))) {
          best = KINDS.get(i).type();
          rank = i;
        }
      }
    }
    return best;
  }

  private static BigDecimal diameter(String text, boolean bare) {
    Set<BigDecimal> found = new TreeSet<>();
    collect(INCHES.matcher(text), found, BigDecimal.ONE);
    collect(CENTIMETRES.matcher(text), found, null);
    if (found.isEmpty()) {
      collect(BEFORE_TYPE.matcher(text), found, BigDecimal.ONE);
      collect(AFTER_TYPE.matcher(text), found, BigDecimal.ONE);
    }
    if (found.isEmpty() && bare) {
      collect(BARE.matcher(text), found, BigDecimal.ONE);
    }
    return found.size() == 1 ? found.iterator().next() : null;
  }

  /** {@code factor} null means centimetres, rounded to the nearest half inch. */
  private static void collect(Matcher matcher, Set<BigDecimal> found, BigDecimal factor) {
    while (matcher.find()) {
      BigDecimal number = new BigDecimal(matcher.group(1).replace(',', '.'));
      BigDecimal inches =
          factor == null
              ? number
                  .divide(CM_PER_INCH, 4, RoundingMode.HALF_UP)
                  .multiply(BigDecimal.TWO)
                  .setScale(0, RoundingMode.HALF_UP)
                  .divide(BigDecimal.TWO, 1, RoundingMode.UNNECESSARY)
              : number;
      if (inches.compareTo(SMALLEST) >= 0 && inches.compareTo(LARGEST) <= 0) {
        found.add(inches.setScale(1, RoundingMode.UNNECESSARY));
      }
    }
  }
}
