package com.cymbalvault.sales.application;

import com.cymbalvault.collection.api.CymbalDescriptions.Condition;
import com.cymbalvault.collection.api.CymbalDirectory.CymbalReference;
import com.cymbalvault.sales.domain.ListingContent;
import com.cymbalvault.sales.domain.ListingStatus;
import com.cymbalvault.sales.domain.MarketplaceListing;
import com.cymbalvault.valuation.api.LatestEstimates.Estimate;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** What the interface shows about listings. */
public final class ListingViews {

  private ListingViews() {}

  /**
   * @param next what the owner can report now
   */
  public record ListingView(
      UUID id,
      CymbalReference cymbal,
      ListingStatus status,
      ListingContent content,
      String url,
      Instant createdAt,
      Instant updatedAt,
      Instant exportedAt,
      Instant publishedAt,
      Set<ListingStatus> next,
      boolean editable,
      long version) {}

  /**
   * @param condition the latest assessment, or null
   * @param estimate what the owner last thought it was worth, or null
   */
  public record ListingDetail(
      ListingView listing,
      List<UUID> usablePhotos,
      Condition condition,
      Estimate estimate,
      List<MarketplaceListing.Change> history) {}
}
