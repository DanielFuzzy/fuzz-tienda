package com.cymbalvault.marketwatch.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** What the rules, and the owner, say about whether a find was wanted. */
public interface ScreeningRepository {

  /** A search that found the offer. */
  record FoundBy(EquipmentCategory category, String words, LeftOut leftOut) {}

  /**
   * @param category of the search that found it first
   * @param searches all that found it, maybe none for an offer from before they were noted
   */
  record Candidate(
      UUID offerId,
      String title,
      ListedAs listedAs,
      EquipmentCategory category,
      List<FoundBy> searches) {}

  /** Those of the given offers whose content is still kept. */
  List<Candidate> candidates(List<UUID> offerIds);

  /** Offers that a search found and whose content is still kept. */
  List<UUID> foundBy(UUID definitionId);

  /** Offers that the given version of the rules has not looked at yet. */
  List<UUID> unscreened(int rules, int limit);

  /**
   * Keeps what the rules say. What the owner confirmed stays confirmed.
   *
   * @param screening null when it may be a cymbal
   * @param cymbal whether it surely is one
   */
  void keep(UUID offerId, Screening screening, boolean cymbal, int rules);

  /** The owner wants it after all, whatever the rules say. */
  void confirm(UUID offerId, Instant now);
}
