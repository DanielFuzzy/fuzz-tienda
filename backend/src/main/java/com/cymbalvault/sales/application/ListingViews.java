package com.cymbalvault.sales.application;

import com.cymbalvault.collection.api.CymbalDescriptions.Condition;
import com.cymbalvault.collection.api.CymbalDirectory.CymbalReference;
import com.cymbalvault.currency.api.CurrentRates.Converted;
import com.cymbalvault.sales.domain.ListingContent;
import com.cymbalvault.sales.domain.ListingStatus;
import com.cymbalvault.sales.domain.MarketplaceListing;
import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.valuation.api.LatestEstimates.Estimate;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** What the interface shows about listings. */
public final class ListingViews {

  private ListingViews() {}

  /**
   * Whether the owner has the cymbal, and whether buyers are told so.
   *
   * @param noteCurrent false when the text of the listing says something else
   */
  public record Arrival(
      boolean onItsWay, LocalDate expectedFrom, LocalDate expectedBy, boolean noteCurrent) {}

  /**
   * @param inReportingCurrency the price at the current rate, or null when it is in that currency
   *     already or no rate is known
   * @param next what the owner can report now
   * @param soldFor what the sale that ended it brought in, or null while that is not recorded
   */
  public record ListingView(
      UUID id,
      CymbalReference cymbal,
      ListingStatus status,
      ListingContent content,
      Converted inReportingCurrency,
      String url,
      Instant createdAt,
      Instant updatedAt,
      Instant exportedAt,
      Instant publishedAt,
      Set<ListingStatus> next,
      boolean editable,
      Arrival arrival,
      Money soldFor,
      long version) {}

  /**
   * @param condition the latest assessment, or null
   * @param estimate what the owner last thought it was worth, or null
   * @param cost everything paid for it in the reporting currency, or null while unknown
   * @param marginPercent what the owner usually adds to the cost, or null
   */
  public record ListingDetail(
      ListingView listing,
      List<UUID> usablePhotos,
      Condition condition,
      Estimate estimate,
      Money cost,
      Integer marginPercent,
      List<MarketplaceListing.Change> history) {}
}
