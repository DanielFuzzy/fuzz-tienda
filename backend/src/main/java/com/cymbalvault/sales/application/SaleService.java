package com.cymbalvault.sales.application;

import com.cymbalvault.collection.api.CymbalDirectory;
import com.cymbalvault.sales.api.SalePrices;
import com.cymbalvault.sales.domain.Holds;
import com.cymbalvault.sales.domain.ListingRepository;
import com.cymbalvault.sales.domain.ListingStatus;
import com.cymbalvault.sales.domain.MarketplaceListing;
import com.cymbalvault.sales.domain.MarketplaceListing.AskedPrice;
import com.cymbalvault.sales.domain.Sale;
import com.cymbalvault.sales.domain.SaleRepository;
import com.cymbalvault.shared.application.DomainEventPublisher;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.shared.domain.NotFoundException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What sales really brought in. */
@Service
@Transactional
public class SaleService implements SalePrices {

  /**
   * @param asked the price of the listing that ended with it, or null
   * @param received the price without the known costs
   * @param costsKnown false when a cost is missing, so that less may have been received
   */
  public record SaleView(
      UUID id,
      UUID listingId,
      Sale.Details details,
      Money asked,
      BigDecimal received,
      boolean costsKnown,
      long version) {}

  /**
   * @param asked every price that was asked for the cymbal, the latest first
   * @param openListing whether recording a sale ends a listing
   */
  public record SaleHistory(List<SaleView> sales, List<AskedPrice> asked, boolean openListing) {}

  private final SaleRepository sales;
  private final ListingRepository listings;
  private final Holds holds;
  private final CymbalDirectory cymbals;
  private final DomainEventPublisher events;
  private final Clock clock;

  SaleService(
      SaleRepository sales,
      ListingRepository listings,
      Holds holds,
      CymbalDirectory cymbals,
      DomainEventPublisher events,
      Clock clock) {
    this.sales = sales;
    this.listings = listings;
    this.holds = holds;
    this.cymbals = cymbals;
    this.events = events;
    this.clock = clock;
  }

  /** Ends the listing of the cymbal too. Works for archived cymbals, which may be sold long ago. */
  public UUID record(UUID cymbalId, Sale.Details details) {
    requireCymbal(cymbalId);
    requireNotHeld(holds, cymbalId);
    requireFreeDay(cymbalId, null, details);
    return sell(cymbalId, details);
  }

  /**
   * For a purchase in the shop, after its hold was checked.
   *
   * @return false when a sale on that day is already recorded, so that this can't be another one
   */
  boolean sellIfFree(UUID cymbalId, Sale.Details details) {
    if (taken(cymbalId, null, details)) {
      return false;
    }
    sell(cymbalId, details);
    return true;
  }

  /** Somebody may be paying for it at this moment, and could no longer get it. */
  static void requireNotHeld(Holds holds, UUID cymbalId) {
    holds.lock(List.of(cymbalId));
    if (holds.holderOf(cymbalId).isPresent()) {
      throw new ConflictException(
          "cymbal_in_checkout",
          "Somebody is paying for this cymbal in the shop right now. See the orders");
    }
  }

  private UUID sell(UUID cymbalId, Sale.Details details) {
    MarketplaceListing listing = listingOf(cymbalId).orElse(null);
    if (listing != null && listing.status().active()) {
      listing.sold(clock.instant());
      listings.save(listing);
      events.publishEventsOf(listing);
    }
    // Nobody was ever asked for the price of a draft.
    boolean offered = listing != null && listing.status() == ListingStatus.SOLD;
    Sale sale =
        new Sale(
            UUID.randomUUID(),
            cymbalId,
            offered ? listing.id() : null,
            details,
            clock.instant(),
            0);
    sales.add(sale);
    return sale.id();
  }

  public void correct(UUID id, long version, Sale.Details details) {
    Sale sale = require(id, version);
    requireFreeDay(sale.cymbalId(), id, details);
    sales.save(
        new Sale(id, sale.cymbalId(), sale.listingId(), details, sale.recordedAt(), version));
  }

  /** For mistakes. The listing stays as it is. */
  public void remove(UUID id, long version) {
    sales.remove(require(id, version), clock.instant());
  }

  @Transactional(readOnly = true)
  public SaleHistory ofCymbal(UUID cymbalId) {
    requireCymbal(cymbalId);
    List<MarketplaceListing> offered =
        listings.findAll().stream().filter(each -> each.cymbalId().equals(cymbalId)).toList();
    return new SaleHistory(
        sales.findAll().stream()
            .filter(each -> each.cymbalId().equals(cymbalId))
            .map(each -> view(each, offered))
            .toList(),
        offered.stream()
            .flatMap(each -> listings.prices(each.id()).stream())
            .sorted(Comparator.comparing(AskedPrice::at).reversed())
            .toList(),
        offered.stream().anyMatch(each -> each.status().active()));
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<Money> asking(UUID cymbalId) {
    return listings.findAll().stream()
        .filter(each -> each.cymbalId().equals(cymbalId) && each.status().active())
        .map(each -> each.content().price())
        .filter(Objects::nonNull)
        .findFirst();
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<Offer> offer(UUID cymbalId) {
    return listings.findAll().stream()
        .filter(each ->
            each.cymbalId().equals(cymbalId)
                && each.status().active()
                && each.progress().publishedAt() != null
                && each.content().price() != null)
        .findFirst()
        .map(each -> {
          Instant published = each.progress().publishedAt();
          Instant since =
              listings.prices(each.id()).stream()
                  .map(AskedPrice::at)
                  .filter(published::isBefore)
                  .max(Comparator.naturalOrder())
                  .orElse(published);
          return new Offer(each.content().price(), since.atOffset(ZoneOffset.UTC).toLocalDate());
        });
  }

  @Override
  @Transactional(readOnly = true)
  public List<Sold> sold(UUID cymbalId) {
    return sales.findAll().stream()
        .filter(each -> each.cymbalId().equals(cymbalId))
        .map(each -> sold(each.details()))
        .toList();
  }

  @Override
  @Transactional(readOnly = true)
  public List<SoldCymbal> allSold() {
    return sales.findAll().stream()
        .map(each -> new SoldCymbal(each.cymbalId(), sold(each.details())))
        .toList();
  }

  private static Sold sold(Sale.Details details) {
    return new Sold(
        details.soldOn(),
        details.price(),
        details.costs().fees(),
        details.costs().shipping(),
        details.costs().other());
  }

  private static SaleView view(Sale sale, List<MarketplaceListing> offered) {
    return new SaleView(
        sale.id(),
        sale.listingId(),
        sale.details(),
        offered.stream()
            .filter(each -> each.id().equals(sale.listingId()))
            .map(each -> each.content().price())
            .filter(Objects::nonNull)
            .findFirst()
            .orElse(null),
        sale.details().received(),
        sale.details().costs().complete(),
        sale.version());
  }

  /** The open one, or the last one that was reported as sold without an amount. */
  private Optional<MarketplaceListing> listingOf(UUID cymbalId) {
    List<MarketplaceListing> offered =
        listings.findAll().stream().filter(each -> each.cymbalId().equals(cymbalId)).toList();
    Set<UUID> known =
        sales.findAll().stream()
            .map(Sale::listingId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
    return offered.stream()
        .filter(each -> each.status().active())
        .findFirst()
        .or(() ->
            offered.stream()
                .filter(each -> each.status() == ListingStatus.SOLD && !known.contains(each.id()))
                .findFirst());
  }

  private Sale require(UUID id, long version) {
    Sale sale =
        sales
            .findById(id)
            .orElseThrow(() -> new NotFoundException("sale_not_found", "Sale not found"));
    if (sale.version() != version) {
      throw new ConflictException(
          "stale_version", "This record was changed in the meantime. Reload it");
    }
    return sale;
  }

  private void requireCymbal(UUID cymbalId) {
    if (cymbals.find(cymbalId).isEmpty()) {
      throw new NotFoundException("cymbal_not_found", "Cymbal not found");
    }
  }

  private void requireFreeDay(UUID cymbalId, UUID except, Sale.Details details) {
    if (taken(cymbalId, except, details)) {
      throw new ConflictException(
          "sale_exists", "A sale of this cymbal on that day is already recorded");
    }
  }

  private boolean taken(UUID cymbalId, UUID except, Sale.Details details) {
    return sales.findAll().stream()
        .anyMatch(each ->
            each.cymbalId().equals(cymbalId)
                && !each.id().equals(except)
                && each.details().soldOn().equals(details.soldOn()));
  }
}
