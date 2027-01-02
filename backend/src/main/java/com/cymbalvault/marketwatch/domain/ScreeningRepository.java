package com.cymbalvault.marketwatch.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** What the rules, and the owner, say about whether a find is a cymbal. */
public interface ScreeningRepository {

  /**
   * @param searched the words of all searches that found it
   * @param onlyCymbals whether every search that found it was for cymbals
   */
  record Candidate(
      UUID offerId, String title, ListedAs listedAs, String searched, boolean onlyCymbals) {}

  /** Those of the given offers whose content is still kept. */
  List<Candidate> candidates(List<UUID> offerIds);

  /** Offers that the given version of the rules has not looked at yet. */
  List<UUID> unscreened(int rules, int limit);

  /**
   * Keeps what the rules say. What the owner confirmed stays confirmed.
   *
   * @param screening null when it may be a cymbal
   * @param cymbal whether it surely is one
   */
  void keep(UUID offerId, Screening screening, boolean cymbal, int rules);

  /** The owner says that it is a cymbal. */
  void confirm(UUID offerId, Instant now);
}
