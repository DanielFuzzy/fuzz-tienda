package com.cymbalvault.aiingestion.application;

import com.cymbalvault.aiingestion.domain.Confidence;
import com.cymbalvault.aiingestion.domain.OwnerLanguage;
import com.cymbalvault.aiingestion.domain.Proposal;
import com.cymbalvault.aiingestion.domain.ProposedField;
import java.util.List;

/**
 * Port to whatever reads photos and evidence. Another provider needs another implementation of this
 * interface and nothing else.
 */
public interface CymbalAnalyst {

  /** Trying again would not help. The message is shown to the owner. */
  class AnalysisImpossibleException extends RuntimeException {
    public AnalysisImpossibleException(String message) {
      super(message);
    }
  }

  record SourceFile(String fileName, boolean evidence, String contentType, byte[] content) {}

  /**
   * What the owner said about earlier suggestions. It is right, whatever the photos seem to show.
   */
  record Correction(String note, List<Proposal> earlier) {}

  /**
   * @param text null when the owner pasted none
   * @param uploadNote what the owner said about all photos of the upload, which can show several
   *     cymbals, or null
   * @param correction null the first time
   * @param language the one to answer in
   */
  record Material(
      String text,
      String uploadNote,
      List<SourceFile> files,
      Correction correction,
      OwnerLanguage language) {}

  /**
   * An unchecked suggestion.
   *
   * @param file position in the list of files, starting at 1, or 0 for the pasted text and the
   *     notes
   */
  record Suggestion(
      ProposedField field, String value, Confidence confidence, int file, String evidence) {}

  /**
   * @param mainPhoto position of the photo that represents the cymbal best, or 0 for none
   */
  record Analysis(List<Suggestion> suggestions, int mainPhoto) {}

  /**
   * Photos that seem to show the same physical cymbal. Unchecked, too.
   *
   * @param files positions in the list of photos, starting at 1
   * @param evidence what they have in common
   */
  record SuggestedGroup(List<Integer> files, Confidence confidence, String evidence) {}

  enum Side {
    FIRST,
    SECOND,
    NEITHER
  }

  /**
   * Which of two pictures is the right way up.
   *
   * @param marking the writing on the cymbal that shows it, or empty
   */
  record Upright(String marking, Side picture, Confidence confidence) {}

  /**
   * A weight that a page states for the exact model and size.
   *
   * @param url the page. Implementations drop weights from pages that the search didn't return.
   */
  record StatedWeight(int grams, String url) {}

  /** How makers grade it. */
  enum StatedThickness {
    EXTRA_THIN,
    THIN,
    MEDIUM_THIN,
    MEDIUM,
    MEDIUM_HEAVY,
    HEAVY,
    UNKNOWN
  }

  /**
   * @param alloy empty when no page states it
   */
  record WeightFindings(List<StatedWeight> weights, StatedThickness thickness, String alloy) {}

  enum StatedCondition {
    MINT,
    EXCELLENT,
    VERY_GOOD,
    GOOD,
    FAIR,
    POOR,
    UNKNOWN
  }

  /**
   * What a cymbal is offered for.
   *
   * @param price in whole units of the currency
   * @param url the page. Implementations drop prices from pages that the search didn't return.
   * @param sameModel false when it is only similar
   * @param offered maker, model and size as the page says them, or empty
   * @param place the city or state, or empty
   */
  record FoundPrice(
      String title,
      String url,
      int price,
      String currency,
      boolean used,
      StatedCondition condition,
      boolean sameModel,
      String offered,
      String place) {}

  record PriceFindings(List<FoundPrice> prices) {}

  enum NotedType {
    CRASH,
    RIDE,
    HI_HAT,
    SPLASH,
    CHINA,
    CRASH_RIDE,
    EFFECTS,
    BELL,
    GONG,
    OTHER,
    UNKNOWN
  }

  /**
   * A cymbal after the owner's note. What the note leaves as it was is empty, UNKNOWN, 0 for the
   * diameter and -1 for the damage.
   *
   * @param defects how many kinds of damage it has
   */
  record NotedCymbal(
      String manufacturer,
      String productLine,
      String modelName,
      NotedType type,
      double diameterInches,
      StatedCondition condition,
      int defects) {}

  /** False until the owner has set up an account with the provider. */
  boolean available();

  /** Shown to the owner before anything is sent. */
  String name();

  /** Any other exception means "try again later". */
  Analysis analyze(Material material);

  /**
   * Sorts photos of several cymbals. Fails in the same ways as {@link #analyze}.
   *
   * @param note what the owner said about them, or null
   */
  List<SuggestedGroup> group(List<SourceFile> photos, String note, OwnerLanguage language);

  /**
   * Compares two pictures of the same photo, of which one is turned by 180 degrees. Fails in the
   * same ways as {@link #analyze}, but soon.
   */
  Upright upright(SourceFile first, SourceFile second);

  /**
   * Understands what the owner says about one cymbal. Fails in the same ways as {@link #analyze},
   * but soon.
   *
   * @param cymbal what is known so far, in words
   */
  NotedCymbal readNote(String cymbal, String note);

  /**
   * Searches the web for what one cymbal of a model weighs. Fails in the same ways as {@link
   * #analyze}, but sooner.
   *
   * @param model its names, kind and size in words
   */
  WeightFindings searchWeight(String model);

  /**
   * Searches the web for what used cymbals of a model, or similar ones, are offered for in Mexico.
   * Fails in the same ways as {@link #analyze}.
   *
   * @param model its names, kind and size in words
   */
  PriceFindings searchPrices(String model);

  /**
   * Searches the web for what a new cymbal of a model costs in Mexico, or else one that comes
   * close. Fails in the same ways as {@link #analyze}, but sooner.
   *
   * @param model its names, kind and size in words
   */
  PriceFindings searchNewPrices(String model);
}
