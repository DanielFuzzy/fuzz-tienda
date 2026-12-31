package com.cymbalvault.sales.application;

import com.cymbalvault.acquisition.api.AcquisitionCosts;
import com.cymbalvault.acquisition.api.CymbalDeliveries;
import com.cymbalvault.acquisition.api.CymbalDeliveries.Expected;
import com.cymbalvault.collection.api.CymbalDescriptions;
import com.cymbalvault.collection.api.CymbalDescriptions.Condition;
import com.cymbalvault.collection.api.CymbalDescriptions.Damage;
import com.cymbalvault.collection.api.CymbalDescriptions.Description;
import com.cymbalvault.collection.api.CymbalDirectory;
import com.cymbalvault.collection.api.CymbalDirectory.CymbalReference;
import com.cymbalvault.currency.api.CurrentRates;
import com.cymbalvault.currency.api.CurrentRates.Converted;
import com.cymbalvault.currency.api.ReportingCurrency;
import com.cymbalvault.media.api.SalePhotos;
import com.cymbalvault.sales.api.ListingPreparation;
import com.cymbalvault.sales.application.ListingViews.Arrival;
import com.cymbalvault.sales.application.ListingViews.ListingDetail;
import com.cymbalvault.sales.application.ListingViews.ListingView;
import com.cymbalvault.sales.domain.Holds;
import com.cymbalvault.sales.domain.ListingContent;
import com.cymbalvault.sales.domain.ListingRepository;
import com.cymbalvault.sales.domain.ListingStatus;
import com.cymbalvault.sales.domain.MarketplaceListing;
import com.cymbalvault.sales.domain.Sale;
import com.cymbalvault.sales.domain.SaleCondition;
import com.cymbalvault.sales.domain.SaleRepository;
import com.cymbalvault.sales.domain.SellingSetup;
import com.cymbalvault.sales.domain.SellingSetupRepository;
import com.cymbalvault.shared.application.DomainEventPublisher;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.valuation.api.LatestEstimates;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Writing, approving and following listings. */
@Service
@Transactional
public class SalesService implements ListingPreparation {

  private final ListingRepository listings;
  private final SaleRepository sales;
  private final Holds holds;
  private final SellingSetupRepository setups;
  private final CymbalDirectory cymbals;
  private final CymbalDescriptions descriptions;
  private final SalePhotos photos;
  private final LatestEstimates estimates;
  private final AcquisitionCosts costs;
  private final CymbalDeliveries deliveries;
  private final ReportingCurrency reporting;
  private final CurrentRates rates;
  private final DomainEventPublisher events;
  private final Clock clock;

  SalesService(
      ListingRepository listings,
      SaleRepository sales,
      Holds holds,
      SellingSetupRepository setups,
      CymbalDirectory cymbals,
      CymbalDescriptions descriptions,
      SalePhotos photos,
      LatestEstimates estimates,
      AcquisitionCosts costs,
      CymbalDeliveries deliveries,
      ReportingCurrency reporting,
      CurrentRates rates,
      DomainEventPublisher events,
      Clock clock) {
    this.listings = listings;
    this.sales = sales;
    this.holds = holds;
    this.setups = setups;
    this.cymbals = cymbals;
    this.descriptions = descriptions;
    this.photos = photos;
    this.estimates = estimates;
    this.costs = costs;
    this.deliveries = deliveries;
    this.reporting = reporting;
    this.rates = rates;
    this.events = events;
    this.clock = clock;
  }

  /** The price is left to the owner. */
  @Override
  public UUID start(UUID cymbalId, Locale language) {
    requireInCollection(cymbalId);
    if (listings.findAll().stream()
        .anyMatch(each -> each.cymbalId().equals(cymbalId) && each.status().active())) {
      throw new ConflictException("listing_exists", "This cymbal already has a listing");
    }
    Description facts = descriptions.describe(cymbalId).orElseThrow(SalesService::noCymbal);
    Condition condition = descriptions.condition(cymbalId).orElse(null);
    SellingSetup setup = setups.current();
    ListingWriter writer = new ListingWriter(language);
    MarketplaceListing listing =
        MarketplaceListing.draft(
            cymbalId,
            new ListingContent(
                writer.title(facts),
                DeliveryNote.renew(
                    writer.description(facts, condition),
                    deliveries.onTheirWay().get(cymbalId),
                    language),
                null,
                setup.category(),
                condition == null
                    ? null
                    : SaleCondition.suggest(
                        condition.grade(),
                        condition.damage().stream().map(Damage::type).collect(Collectors.toSet())),
                setup.location(),
                photos.ofCymbal(cymbalId).suggested().stream()
                    .limit(ListingContent.MOST_PHOTOS)
                    .toList()),
            clock.instant());
    listings.add(listing);
    events.publishEventsOf(listing);
    return listing.id();
  }

  public void edit(UUID id, long version, ListingContent content) {
    change(
        id,
        version,
        listing -> {
          requireInCollection(listing.cymbalId());
          requireOwnPhotos(listing.cymbalId(), content.photos());
          listing.edit(content, clock.instant());
        });
  }

  public void approve(UUID id, long version) {
    change(
        id,
        version,
        listing -> {
          requireInCollection(listing.cymbalId());
          requireOwnPhotos(listing.cymbalId(), listing.content().photos());
          listing.approve(clock.instant());
        });
  }

  /** Says in the listing when the cymbal is expected, or no longer says it. */
  public void renewDeliveryNote(UUID id, long version, Locale language) {
    change(
        id,
        version,
        listing ->
            listing.rewrite(
                DeliveryNote.renew(
                    listing.content().description(),
                    deliveries.onTheirWay().get(listing.cymbalId()),
                    language),
                clock.instant()));
  }

  /** For a published listing, after the owner has changed the price on the marketplace. */
  public void reprice(UUID id, long version, Money price) {
    change(id, version, listing -> listing.reprice(price, clock.instant()));
  }

  /** Works for archived cymbals too, because a sale often archives the cymbal first. */
  public void report(UUID id, long version, ListingStatus status, String url, String note) {
    change(
        id,
        version,
        listing -> {
          if (status == ListingStatus.SOLD) {
            SaleService.requireNotHeld(holds, listing.cymbalId());
          }
          listing.report(status, url, note, clock.instant());
        });
  }

  /**
   * All or none.
   *
   * @param versions the versions that were exported, by listing
   */
  void markExported(Map<UUID, Long> versions) {
    versions.forEach(
        (id, version) -> change(id, version, listing -> listing.exported(clock.instant())));
  }

  @Transactional(readOnly = true)
  public List<ListingView> all() {
    List<MarketplaceListing> all = listings.findAll();
    Map<UUID, CymbalReference> names =
        cymbals.findAll(all.stream().map(MarketplaceListing::cymbalId).collect(Collectors.toSet()));
    Map<UUID, Expected> expected = deliveries.onTheirWay();
    Map<UUID, Money> sold = soldFor();
    return all.stream()
        .map(each ->
            view(
                each,
                names.get(each.cymbalId()),
                expected.get(each.cymbalId()),
                sold.get(each.id())))
        .toList();
  }

  @Transactional(readOnly = true)
  public ListingDetail detail(UUID id) {
    MarketplaceListing listing = require(id);
    UUID cymbalId = listing.cymbalId();
    return new ListingDetail(
        view(
            listing,
            cymbals.find(cymbalId).orElseThrow(SalesService::noCymbal),
            deliveries.onTheirWay().get(cymbalId),
            soldFor().get(id)),
        photos.ofCymbal(cymbalId).usable(),
        descriptions.condition(cymbalId).orElse(null),
        estimates.of(cymbalId).orElse(null),
        costs.inReportingCurrency().get(cymbalId),
        setups.current().marginPercent(),
        listings.history(id));
  }

  /** For an export: approved, still in the collection, and with photos that still exist. */
  @Transactional(readOnly = true)
  MarketplaceListing exportable(UUID id) {
    MarketplaceListing listing = require(id);
    listing.requireExportable();
    requireInCollection(listing.cymbalId());
    requireOwnPhotos(listing.cymbalId(), listing.content().photos());
    return listing;
  }

  private void change(UUID id, long version, Consumer<MarketplaceListing> action) {
    MarketplaceListing listing = require(id);
    if (listing.version() != version) {
      throw new ConflictException(
          "stale_version", "This record was changed in the meantime. Reload it");
    }
    action.accept(listing);
    listings.save(listing);
    events.publishEventsOf(listing);
  }

  private MarketplaceListing require(UUID id) {
    return listings
        .findById(id)
        .orElseThrow(() -> new NotFoundException("listing_not_found", "Listing not found"));
  }

  private void requireInCollection(UUID cymbalId) {
    if (cymbals.find(cymbalId).orElseThrow(SalesService::noCymbal).archived()) {
      throw new RuleViolationException(
          "cymbal_archived", "This cymbal is archived. Restore it before selling it");
    }
  }

  private void requireOwnPhotos(UUID cymbalId, List<UUID> chosen) {
    if (!photos.ofCymbal(cymbalId).usable().containsAll(chosen)) {
      throw new RuleViolationException(
          "photo_not_usable", "One of the photos is no longer there. Choose the photos again");
    }
  }

  private static NotFoundException noCymbal() {
    return new NotFoundException("cymbal_not_found", "Cymbal not found");
  }

  private Converted converted(Money price) {
    return reporting
        .current()
        .filter(currency -> price != null && !currency.equals(price.currency()))
        .flatMap(currency -> rates.convert(price, currency))
        .orElse(null);
  }

  /** By listing. */
  private Map<UUID, Money> soldFor() {
    return sales.findAll().stream()
        .filter(each -> each.listingId() != null)
        .collect(
            Collectors.toMap(
                Sale::listingId, each -> each.details().price(), (latest, _) -> latest));
  }

  private ListingView view(
      MarketplaceListing listing, CymbalReference cymbal, Expected expected, Money soldFor) {
    MarketplaceListing.Progress progress = listing.progress();
    return new ListingView(
        listing.id(),
        cymbal,
        listing.status(),
        listing.content(),
        converted(listing.content().price()),
        progress.url(),
        listing.createdAt(),
        progress.updatedAt(),
        progress.exportedAt(),
        progress.publishedAt(),
        listing.status().reportable(),
        listing.status().editable(),
        new Arrival(
            expected != null,
            expected == null ? null : expected.from(),
            expected == null ? null : expected.by(),
            !listing.status().active()
                || DeliveryNote.isCurrent(listing.content().description(), expected)),
        soldFor,
        listing.version());
  }
}
