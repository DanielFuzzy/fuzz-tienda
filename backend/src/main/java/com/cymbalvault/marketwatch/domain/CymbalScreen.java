package com.cymbalvault.marketwatch.domain;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Tells stands, bags and other things apart from cymbals, since a marketplace returns whatever has
 * the word "cymbal" in its title. Fixed rules over text of strangers, without an AI (ADR 0072). In
 * doubt a find stays: one too many costs a glance, a missed one is lost.
 */
public final class CymbalScreen {

  /** Raise it with every change of the rules, so that known finds are looked at again. */
  public static final int RULES = 2;

  private record Accessory(String name, Pattern words) {}

  /** What is sold for cymbals, or looks like one. The name is shown to the owner. */
  private static final List<Accessory> ACCESSORIES =
      List.of(
          accessory("stand", "stands?"),
          accessory("arm", "arms?"),
          accessory("boom", "booms?"),
          accessory("mount", "mounts?|mounting"),
          accessory("holder", "holders?|hangers?"),
          accessory("clamp", "clamps?|brackets?"),
          accessory("adapter", "adapt[eo]rs?|attachments?"),
          accessory("rack", "racks?"),
          accessory("hardware", "hardware"),
          accessory("tilter", "tilters?"),
          accessory("felt", "felts?"),
          accessory("sleeve", "sleeves?"),
          accessory("washer", "washers?"),
          accessory("wing nut", "wing[ -]?nuts?"),
          accessory("clutch", "clutch(?:es)?"),
          accessory("topper", "toppers?"),
          accessory("sizzler", "sizzlers?"),
          accessory("pedal", "pedals?"),
          accessory("bag", "bags?|gig[ -]?bags?|backpacks?"),
          accessory("case", "cases?"),
          accessory("cover", "covers?"),
          accessory("cleaner", "cleaners?|polish"),
          accessory("mute", "mutes?|silencers?|dampeners?"),
          accessory("pad", "pads?"),
          accessory("trigger", "triggers?"),
          accessory("sticks", "sticks|drumsticks?|mallets?"),
          accessory("drum set", "drum[ -]?(?:sets?|kits?)"),
          accessory("drum head", "drum[ -]?heads?"),
          accessory("shirt", "(?:t-?)?shirts?|hoodies?"),
          accessory("sticker", "stickers?|decals?"),
          accessory("poster", "posters?|catalog(?:ue)?s?|brochures?"),
          accessory("jewelry", "keychains?|earrings?|necklaces?"),
          accessory("stand", "soportes?|atril(?:es)?"),
          accessory("bag", "fundas?|estuches?"));

  /** What follows comes along or is only mentioned: "Ride with bag", "Crash for drum set". */
  private static final Pattern BESIDES =
      Pattern.compile(
          "\\b(?:with|w|incl|includes?|including|no|without|for|fits|free|con|sin|para|incluye)\\b"
              + "|(?<!\\d)(?<!\\d\\s)\\bin\\b",
          Pattern.CASE_INSENSITIVE);

  /** Joins things of the same rank, so what stands before has to be a cymbal without a doubt. */
  private static final Pattern JOINED =
      Pattern.compile("[&+,;|(/]|\\s[-–—]\\s|\\b(?:and|plus|y)\\b", Pattern.CASE_INSENSITIVE);

  private static final Pattern INCLUDED =
      Pattern.compile("^\\W*(?:is\\s+)?(?:included|incl|incluid[oa])\\b", Pattern.CASE_INSENSITIVE);

  private static final Pattern CYMBAL =
      Pattern.compile("\\b(?:cymbals?|platillos?)\\b", Pattern.CASE_INSENSITIVE);

  private static final Pattern MAKER =
      Pattern.compile(
          "\\b(?:zildjian|sabian|paiste|meinl|istanbul|agop|mehmet|bosphorus|wuhan|ufip|stagg"
              + "|anatolian|masterwork|amedia|dream|turkish)\\b",
          Pattern.CASE_INSENSITIVE);

  private CymbalScreen() {}

  /**
   * Whether it is surely a cymbal, whatever the search was for. Stricter than {@link #screen},
   * which keeps what is in doubt.
   */
  public static boolean isCymbal(String title, ListedAs listedAs) {
    if (title == null || title.isBlank() || screen(title, listedAs, null).isPresent()) {
      return false;
    }
    if (listedAs == ListedAs.CYMBALS) {
      return true;
    }
    boolean named = CYMBAL.matcher(title).find();
    boolean made = MAKER.matcher(title).find();
    // A "20 inch ride" in another category may be a bicycle.
    return soundsLikeCymbal(title)
        ? listedAs == null || named || made
        : listedAs == null && named && made;
  }

  /**
   * @param listedAs where the marketplace lists it, or null when it didn't say
   * @param searched the words of the searches that found it. What the owner asks for is no mistake.
   * @return why it is set aside, or empty when it may be a cymbal
   */
  public static Optional<Screening> screen(String title, ListedAs listedAs, String searched) {
    if (title == null || title.isBlank()) {
      return Optional.empty();
    }
    String wanted = withoutExcluded(searched);
    Accessory named = null;
    int from = title.length();
    int to = from;
    for (Accessory accessory : ACCESSORIES) {
      Matcher word = accessory.words().matcher(title);
      if (word.find() && word.start() < from && !accessory.words().matcher(wanted).find()) {
        named = accessory;
        from = word.start();
        to = word.end();
      }
    }
    if (named != null && !comesAlong(title, from, to)) {
      return Optional.of(new Screening(Screening.Reason.TITLE_WORD, named.name()));
    }
    return listedAs == ListedAs.OTHER && !soundsLikeCymbal(title)
        ? Optional.of(new Screening(Screening.Reason.LISTED_ELSEWHERE, null))
        : Optional.empty();
  }

  /** Whether the first accessory of the title only comes with a cymbal that is named before it. */
  private static boolean comesAlong(String title, int from, int to) {
    String before = title.substring(0, from);
    if (INCLUDED.matcher(title.substring(to)).find() && namesCymbal(before)) {
      return true;
    }
    Matcher besides = BESIDES.matcher(before);
    while (besides.find()) {
      if (namesCymbal(before.substring(0, besides.start()))) {
        return true;
      }
    }
    Matcher joined = JOINED.matcher(before);
    while (joined.find()) {
      CymbalTitle main = CymbalTitle.read(before.substring(0, joined.start()));
      if (main.type() != null && main.diameterInches() != null) {
        return true;
      }
    }
    return false;
  }

  private static boolean namesCymbal(String text) {
    return CYMBAL.matcher(text).find() || CymbalTitle.read(text).type() != null;
  }

  private static boolean soundsLikeCymbal(String title) {
    CymbalTitle read = CymbalTitle.read(title);
    return read.type() != null && (read.diameterInches() != null || CYMBAL.matcher(title).find());
  }

  /** "cymbal -stand" doesn't ask for a stand. */
  private static String withoutExcluded(String searched) {
    return searched == null
        ? ""
        : Arrays.stream(searched.split("\\s+"))
            .filter(word -> !word.startsWith("-"))
            .collect(Collectors.joining(" "));
  }

  private static Accessory accessory(String name, String words) {
    return new Accessory(
        name,
        Pattern.compile(
            "\\b(?:" + words + ")\\b", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE));
  }
}
