package com.cymbalvault.marketwatch.domain;

/**
 * Why a find is set aside.
 *
 * @param word the word that the title contains: one of our list with {@link Reason#TITLE_WORD}, one
 *     of the owner with {@link Reason#OWN_WORD}
 */
public record Screening(Reason reason, String word) {

  public enum Reason {
    /** The title names an accessory, such as a stand. */
    TITLE_WORD,
    /** Listed in another category, and the title doesn't sound like a cymbal either. */
    LISTED_ELSEWHERE,
    /** The title has a word that the owner leaves out of the search. */
    OWN_WORD
  }
}
