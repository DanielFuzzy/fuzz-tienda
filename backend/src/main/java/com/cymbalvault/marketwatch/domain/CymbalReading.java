package com.cymbalvault.marketwatch.domain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Which cymbal a listing offers, read by fixed rules. Makers, series and the words of a model come
 * from the lists below, so that hardly any text of a stranger gets further. Only a series that is
 * on no list is taken as the seller filled it in, when it looks like a name. What is not said is
 * null and never guessed.
 *
 * @param type a name of the collection's cymbal types, or null
 * @param grade only where the source knows one. "Used" says nothing
 * @param damage kinds of damage that the seller mentions, such as "crack"
 * @param several whether more than one cymbal seems to be offered, so that one price fits none
 */
public record CymbalReading(
    String manufacturer,
    String productLine,
    String modelName,
    String type,
    BigDecimal diameterInches,
    String grade,
    List<String> damage,
    boolean several) {

  /** The series that each maker has sold. The longest one that is named counts. */
  private static final Map<String, List<String>> MAKERS =
      Map.ofEntries(
          Map.entry(
              "Zildjian",
              List.of(
                  "A Custom",
                  "K Custom",
                  "Z Custom",
                  "K Constantinople",
                  "K Sweet",
                  "K Light",
                  "K Cluster",
                  "S Family",
                  "I Family",
                  "Planet Z",
                  "ZBT Plus",
                  "ZBT",
                  "ZHT",
                  "ZXT",
                  "L80",
                  "Gen16",
                  "Kerope",
                  "Armand",
                  "Scimitar",
                  "Avedis",
                  "FX",
                  "Oriental",
                  "A",
                  "K",
                  "S",
                  "Z",
                  "I")),
          Map.entry(
              "Sabian",
              List.of(
                  "AAX",
                  "HHX",
                  "AA",
                  "HH",
                  "B8X",
                  "B8 Pro",
                  "B8",
                  "SBR",
                  "XSR",
                  "XS20",
                  "Paragon",
                  "Artisan",
                  "Crescent",
                  "FRX",
                  "SR2",
                  "Solar",
                  "Quiet Tone",
                  "Vault",
                  "Signature",
                  "Pro")),
          Map.entry(
              "Paiste",
              List.of(
                  "2002",
                  "Giant Beat",
                  "Formula 602",
                  "602",
                  "Twenty",
                  "Masters",
                  "Rude",
                  "PST X",
                  "PST 8",
                  "PST 7",
                  "PST 5",
                  "PST 3",
                  "PST8",
                  "PST7",
                  "PST5",
                  "PST3",
                  "Alpha",
                  "Dimensions",
                  "Innovations",
                  "Signature",
                  "Traditional",
                  "Traditionals",
                  "Stambul",
                  "Sound Formula",
                  "Color Sound",
                  "101",
                  "201",
                  "302",
                  "400",
                  "404",
                  "505",
                  "802",
                  "900",
                  "1000",
                  "2000",
                  "3000")),
          Map.entry(
              "Meinl",
              List.of(
                  "Byzance",
                  "Classics Custom",
                  "Classics",
                  "HCS",
                  "MCS",
                  "Mb8",
                  "Mb10",
                  "Mb20",
                  "Pure Alloy Custom",
                  "Pure Alloy",
                  "Generation X",
                  "Soundcaster Custom",
                  "Soundcaster",
                  "M-Series",
                  "Candela",
                  "Amun",
                  "Lightning",
                  "Raker",
                  "Meteor")),
          Map.entry(
              "Istanbul Agop",
              List.of(
                  "Xist",
                  "Mantra",
                  "Sultan",
                  "Alchemy",
                  "30th Anniversary",
                  "Signature",
                  "Traditional",
                  "OM",
                  "Turk")),
          Map.entry(
              "Istanbul Mehmet",
              List.of("Tony Williams", "Legend", "Nostalgia", "Radiant", "Samatya", "Traditional")),
          Map.entry(
              "Bosphorus",
              List.of(
                  "Master Vintage",
                  "Master",
                  "Antique",
                  "Gold",
                  "Hammer",
                  "Turk",
                  "New Orleans",
                  "Black Pearl",
                  "Traditional")),
          Map.entry(
              "Dream",
              List.of(
                  "Vintage Bliss",
                  "Dark Matter",
                  "Bliss",
                  "Contact",
                  "Energy",
                  "Ignition",
                  "Eclipse")),
          Map.entry("Ufip", List.of("Class", "Bionic", "Experience", "Vibra", "Est. 1931")),
          Map.entry("Wuhan", List.of("457", "S-Series", "Koi", "Ouija", "Western", "Traditional")),
          Map.entry("Stagg", List.of("Genghis", "Sensa", "DH", "SH", "Myra", "Classic")),
          Map.entry("Soultone", List.of("Vintage", "Custom", "Extreme", "Gospel", "Latin")),
          Map.entry("Istanbul", List.of()),
          Map.entry("Turkish", List.of()),
          Map.entry("TRX", List.of("ALT", "BRT", "DRK", "LTD", "MDM", "CRM")),
          Map.entry("Camber", List.of("25", "300", "4000")),
          Map.entry("Krut", List.of()),
          Map.entry("Zyn", List.of()),
          Map.entry("Ajax", List.of()),
          Map.entry("Ludwig", List.of()),
          Map.entry("Premier", List.of()),
          Map.entry("Arborea", List.of()),
          Map.entry("Amedia", List.of()),
          Map.entry("Diril", List.of()),
          Map.entry("Centent", List.of()),
          Map.entry("Trowa", List.of()),
          Map.entry("Saluda", List.of()));

  /** What models are called besides their type, in any order. */
  private static final Set<String> MODEL_WORDS =
      Set.of(
          "extra",
          "paper",
          "thin",
          "medium",
          "heavy",
          "light",
          "fast",
          "dark",
          "bright",
          "rock",
          "ping",
          "power",
          "sweet",
          "new",
          "beat",
          "quick",
          "beats",
          "mastersound",
          "projection",
          "session",
          "jazz",
          "dry",
          "crisp",
          "stage",
          "studio",
          "explosion",
          "ozone",
          "trash",
          "mini",
          "concert",
          "full",
          "sizzle",
          "flat",
          "swish",
          "pang",
          "brilliant",
          "evolution",
          "groove",
          "metal",
          "hybrid",
          "renaissance",
          "earth",
          "mega",
          "raw",
          "uptown",
          "efx",
          "spiral",
          "attack",
          "orchestral",
          "marching",
          "band",
          "hand",
          "suspended",
          "vintage",
          "traditional",
          "overhammered",
          "big",
          "holy",
          "xtreme",
          "wild",
          "blast",
          "dynamo",
          "special",
          "sound",
          "control",
          "edge",
          "bell",
          "deep",
          "clear",
          "warm",
          "soft",
          "foundry",
          "reserve",
          "equal",
          "left",
          "side",
          "mellow",
          "high",
          "low",
          "definition",
          "natural",
          "sand",
          "polished",
          "duo",
          "manhattan",
          "max",
          "stax",
          "remastered",
          "hammered");

  private static final Map<String, String> TYPE_WORD =
      Map.of(
          "CRASH", "Crash",
          "RIDE", "Ride",
          "HI_HAT", "Hi-Hat",
          "SPLASH", "Splash",
          "CHINA", "China",
          "CRASH_RIDE", "Crash Ride",
          "EFFECTS", "Effects",
          "BELL", "Bell",
          "GONG", "Gong");

  private static final Pattern WORD = Pattern.compile("[\\p{L}][\\p{L}\\d]*");
  private static final Pattern TYPE =
      Pattern.compile(
          "hi[- ]?hats?|hihats?|hats|crash[ /-]?ride|ride[ /-]?crash|chinese|china|splash|ride"
              + "|crash|effects?|gong",
          Pattern.CASE_INSENSITIVE);

  /** A name, and no sentence, address or number of a part. */
  private static final Pattern NAME =
      Pattern.compile("[\\p{L}\\d][\\p{L}\\d .&'/-]{0,38}[\\p{L}\\d]|[\\p{L}]");

  private static final Set<String> NO_NAME =
      Set.of(
          "does not apply",
          "n/a",
          "na",
          "no",
          "none",
          "unbranded",
          "unknown",
          "not specified",
          "cymbal",
          "cymbals",
          "see description",
          "see photos",
          "various",
          "generic");

  private static final Pattern SEVERAL =
      Pattern.compile(
          "\\b(?:lot|bundle|box set|cymbals? (?:set|pack)|\\d\\s*-?\\s*(?:pc|pcs|piece|pack))\\b"
              + "|\\bset of (?:[3-9]|three|four|five)\\b",
          Pattern.CASE_INSENSITIVE);

  private static final Map<String, Pattern> DAMAGES =
      Map.of(
          "crack", words("crack(?:s|ed|ing)?|broken"),
          "keyhole", words("key[- ]?hol(?:e|es|ed|ing)"),
          "dent", words("dent(?:s|ed)?|bent|warp(?:s|ed)?"),
          "edge damage", words("chip(?:s|ped)?|flea bites?|edge damage"),
          "repair", words("repair(?:s|ed)?|cut down|drilled out"));

  /** "No cracks, keyholes or dents" praises the cymbal. */
  private static final Pattern DENIED =
      Pattern.compile(
          "\\b(?:no|not|never|without|zero|free of|0)\\b[^.;!\\n]*", Pattern.CASE_INSENSITIVE);

  public CymbalReading {
    damage = List.copyOf(damage);
  }

  /** Nothing is missing that a price depends on, and it is one cymbal. */
  public boolean complete() {
    return manufacturer != null
        && productLine != null
        && modelName != null
        && type != null
        && diameterInches != null
        && !several;
  }

  /**
   * @param known what was worked out already of its size and type, also from the owner's words
   */
  public static CymbalReading of(
      String title, ItemDetails details, ItemCondition condition, CymbalTitle known) {
    String said = title == null ? "" : title;
    String brandSaid = details.first("brand", "manufacturer", "marca");
    String seriesSaid =
        details.first("series", "product line", "cymbal series", "line", "collection");
    String modelSaid = details.first("model", "modelo");

    String maker = maker(brandSaid, said, modelSaid);
    String line = null;
    for (String text : new String[] {seriesSaid, modelSaid, said}) {
      if (line == null && maker != null && text != null) {
        line = line(maker, text, text.equals(said));
      }
    }
    if (line == null) {
      line = name(seriesSaid, maker);
    }
    if (line == null) {
      line = name(modelSaid, maker);
    }

    CymbalTitle sizes =
        known
            .or(
                CymbalTitle.read(
                    details.first("size", "diameter", "cymbal size", "item diameter"), true))
            .or(CymbalTitle.read(details.first("type", "cymbal type"), true));
    return new CymbalReading(
        maker,
        line,
        modelName(said, modelSaid, line, sizes.type()),
        sizes.type(),
        sizes.diameterInches(),
        grade(condition),
        damage(said, details.conditionNote()),
        SEVERAL.matcher(said).find());
  }

  private static String maker(String... texts) {
    for (String text : texts) {
      if (text == null) {
        continue;
      }
      String found =
          MAKERS.keySet().stream()
              .filter(name -> words(Pattern.quote(name)).matcher(text).find())
              .max(Comparator.comparingInt(String::length))
              .orElse(null);
      if (found != null) {
        return found;
      }
    }
    return null;
  }

  private static String line(String maker, String text, boolean title) {
    return MAKERS.get(maker).stream()
        .filter(name ->
            name.length() > 1 || !title
                ? words(Pattern.quote(name)).matcher(text).find()
                : letter(maker, name, text))
        .max(Comparator.comparingInt(String::length))
        .orElse(null);
  }

  /** In a title, "a" is mostly a word. It counts as a series next to the maker, or as "K" alone. */
  private static boolean letter(String maker, String name, String title) {
    String brand = Pattern.quote(maker);
    return Pattern.compile("(?i:" + brand + ")\\s+" + name + "\\b(?!['’])").matcher(title).find()
        || Pattern.compile("\\b" + name + "\\s+(?i:" + brand + ")").matcher(title).find()
        || "K".equals(name) && Pattern.compile("\\bK\\b").matcher(title).find();
  }

  /** What the seller filled in, without the maker, when it looks like a name. */
  private static String name(String text, String maker) {
    if (text == null) {
      return null;
    }
    String rest = maker == null ? text : words(Pattern.quote(maker)).matcher(text).replaceAll(" ");
    rest = rest.replaceAll("\\s+", " ").strip();
    boolean onlyType = TYPE.matcher(rest).replaceAll("").isBlank();
    return !onlyType
            && NAME.matcher(rest).matches()
            && !NO_NAME.contains(rest.toLowerCase(Locale.ROOT))
            && CymbalTitle.read(rest).diameterInches() == null
        ? rest
        : null;
  }

  /** The words of the list that the listing uses, followed by the type: "Fast Crash". */
  private static String modelName(String title, String model, String line, String type) {
    String found = modelWords(title, line);
    if (found.isEmpty() && model != null) {
      found = modelWords(model, line);
    }
    String kind = type == null ? null : TYPE_WORD.get(type);
    if (kind == null) {
      return found.isEmpty() ? null : found;
    }
    return found.isEmpty() || found.equals(kind) ? kind : found + " " + kind;
  }

  private static String modelWords(String text, String line) {
    String rest = line == null ? text : words(Pattern.quote(line)).matcher(text).replaceAll(" ");
    rest = TYPE.matcher(rest).replaceAll(" ");
    List<String> found = new ArrayList<>();
    Matcher words = WORD.matcher(rest);
    while (words.find()) {
      String word = words.group().toLowerCase(Locale.ROOT);
      if (MODEL_WORDS.contains(word)) {
        String written = word.substring(0, 1).toUpperCase(Locale.ROOT) + word.substring(1);
        if (!found.contains(written) && found.size() < 4) {
          found.add(written);
        }
      }
    }
    return found.stream()
        // "Brand new" and "vintage" say something about age, not about the model.
        .filter(word -> !word.equals("New") || found.contains("Beat"))
        .collect(Collectors.joining(" "));
  }

  private static String grade(ItemCondition condition) {
    return switch (condition) {
      case EXCELLENT -> "EXCELLENT";
      case VERY_GOOD -> "VERY_GOOD";
      case GOOD -> "GOOD";
      case FAIR -> "FAIR";
      case FOR_PARTS -> "POOR";
      case NEW, OPEN_BOX -> "MINT";
      case USED -> null;
      case null -> null;
    };
  }

  private static List<String> damage(String title, String note) {
    String told = DENIED.matcher(title + " . " + (note == null ? "" : note)).replaceAll(" ");
    return DAMAGES.entrySet().stream()
        .filter(each -> each.getValue().matcher(told).find())
        .map(Map.Entry::getKey)
        .sorted()
        .toList();
  }

  private static Pattern words(String words) {
    return Pattern.compile(
        "(?<![\\p{L}\\d])(?:" + words + ")(?![\\p{L}\\d])", Pattern.CASE_INSENSITIVE);
  }
}
