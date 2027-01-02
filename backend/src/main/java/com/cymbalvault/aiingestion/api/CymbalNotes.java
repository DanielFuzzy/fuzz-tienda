package com.cymbalvault.aiingestion.api;

import java.math.BigDecimal;

/** Corrects the description of a cymbal by what the owner says about it in their own words. */
public interface CymbalNotes {

  /**
   * Null where something is not known.
   *
   * @param grade a name of the grades of condition
   * @param defects how many kinds of damage are known
   */
  record Described(
      String manufacturer,
      String productLine,
      String modelName,
      String type,
      BigDecimal diameterInches,
      String grade,
      int defects) {}

  /** False until the owner has set up an account with the provider. */
  boolean available();

  /** Whether the owner can also speak. */
  boolean listens();

  /**
   * The owner waits for it.
   *
   * @throws com.cymbalvault.shared.domain.RuleViolationException when it can't be understood now
   */
  Described correct(Described cymbal, String note);
}
