package com.cymbalvault.marketwatch.domain;

/**
 * Why a find of a search for cymbals is set aside.
 *
 * @param word the word of our list that the title contains, only with {@link Reason#TITLE_WORD}
 */
public record Screening(Reason reason, String word) {

  public enum Reason {
    /** The title names an accessory, such as a stand. */
    TITLE_WORD,
    /** Listed in another category, and the title doesn't sound like a cymbal either. */
    LISTED_ELSEWHERE
  }
}
