package com.cymbalvault.marketwatch.application;

import com.cymbalvault.marketwatch.application.ScoutViews.DecisionView;
import com.cymbalvault.marketwatch.application.ScoutViews.ExecutionView;
import com.cymbalvault.marketwatch.application.ScoutViews.SightingView;
import com.cymbalvault.marketwatch.application.ScoutViews.SnapshotView;
import com.cymbalvault.marketwatch.domain.DiscoveredOffer;
import com.cymbalvault.marketwatch.domain.Proposal;
import com.cymbalvault.marketwatch.domain.QuoteCorrection;
import com.cymbalvault.marketwatch.domain.ReviewState;
import com.cymbalvault.marketwatch.domain.Screening;
import com.cymbalvault.marketwatch.domain.Verdict;
import com.cymbalvault.marketwatch.domain.VerdictReason;
import com.cymbalvault.shared.application.PageResult;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Reads for the pages, across the tables of Gear Scout. */
public interface ScoutQueries {

  /**
   * @param search the words of the search that found the offer first, or null when it is gone
   * @param correction what the owner says about its quote, or null
   * @param setAside why it is taken for no cymbal, or null
   */
  record OfferRow(
      DiscoveredOffer offer,
      ReviewState state,
      String note,
      Verdict verdict,
      long reviewVersion,
      SearchWords search,
      QuoteCorrection correction,
      Proposal proposal,
      Screening setAside) {}

  /** What the search that found an offer first says about the item. */
  record SearchWords(String brand, String model, String size, String keywords) {}

  /**
   * @param state only offers in this state, or null for all
   * @param setAside only finds set aside as no cymbal, or only the others, or null for all
   * @param onlyCymbals only what is surely a cymbal, whatever its search was for
   * @param good only offers judged a good deal, or judged not to be one, or null for all
   * @param unavailable only offers that are no longer for sale
   * @param staleBefore only offers last checked before the time given for their provider; empty for
   *     no such limit
   * @param text words in the title, or null
   */
  record OfferFilter(
      ReviewState state,
      Boolean setAside,
      boolean onlyCymbals,
      Boolean good,
      boolean proposed,
      boolean unavailable,
      Map<String, Instant> staleBefore,
      String provider,
      UUID definitionId,
      String text) {}

  /** The latest seen first. */
  PageResult<OfferRow> offers(OfferFilter filter, int page, int size);

  Optional<OfferRow> offer(UUID id);

  List<SnapshotView> snapshots(UUID offerId);

  List<SightingView> sightings(UUID offerId);

  List<DecisionView> decisions(UUID offerId);

  /** The latest first. */
  PageResult<ExecutionView> executions(UUID subscriptionId, UUID definitionId, int page, int size);

  Optional<ExecutionView> execution(UUID id);

  Map<ReviewState, Integer> offerCounts();

  /** How many offers were judged a good deal (true) and not one (false). */
  Map<Boolean, Integer> verdictCounts();

  Map<VerdictReason, Integer> reasonCounts();

  /** New offers by the definition whose subscriptions found them. */
  Map<UUID, Integer> newOffersByDefinition();

  Optional<ExecutionView> lastExecution(String provider);
}
