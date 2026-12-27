package com.cymbalvault.showroom.application;

import com.cymbalvault.collection.api.CymbalShowcase;
import com.cymbalvault.media.api.ShowroomPhotos;
import com.cymbalvault.media.api.ShowroomPhotos.Size;
import com.cymbalvault.sales.api.SaleOffers;
import com.cymbalvault.sales.api.SaleOffers.Offer;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.showroom.application.ShowroomViews.Availability;
import com.cymbalvault.showroom.application.ShowroomViews.Exhibit;
import com.cymbalvault.showroom.application.ShowroomViews.ExhibitDetail;
import com.cymbalvault.showroom.application.ShowroomViews.Price;
import com.cymbalvault.storage.api.StoredCymbalPresence;
import com.cymbalvault.studio.api.CymbalFaces;
import com.cymbalvault.studio.api.CymbalFaces.Side;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;

/**
 * The collection as visitors see it: every cymbal that stands in the two flight cases right now,
 * for sale or not. Being there decides whether one is shown, and the sales only how. It only reads,
 * and it never learns where in the cases a cymbal stands.
 */
@Service
public class ShowroomService {

  private final StoredCymbalPresence presence;
  private final CymbalShowcase cymbals;
  private final SaleOffers offers;
  private final ShowroomPhotos photos;
  private final CymbalFaces faces;
  private final ShopContact contact;
  private final ShopRates rates;

  ShowroomService(
      StoredCymbalPresence presence,
      CymbalShowcase cymbals,
      SaleOffers offers,
      ShowroomPhotos photos,
      CymbalFaces faces,
      ShopContact contact,
      ShopRates rates) {
    this.presence = presence;
    this.cymbals = cymbals;
    this.offers = offers;
    this.photos = photos;
    this.faces = faces;
    this.contact = contact;
    this.rates = rates;
  }

  public ShopContact contact() {
    return contact;
  }

  public List<Exhibit> exhibits() {
    List<CymbalShowcase.Exhibit> shown = shown();
    List<UUID> ids = shown.stream().map(CymbalShowcase.Exhibit::id).toList();
    // Counted among what is shown, so that gaps don't tell how much is not.
    List<UUID> newestFirst =
        shown.stream()
            .sorted(Comparator.comparingInt(CymbalShowcase.Exhibit::recency))
            .map(CymbalShowcase.Exhibit::id)
            .toList();
    Map<UUID, Offer> offered = offers.current();
    Map<UUID, List<UUID>> pictures = photos.of(ids);
    Map<UUID, Map<Side, UUID>> sides = faces.of(ids);
    return shown.stream()
        .map(cymbal ->
            exhibit(
                cymbal,
                newestFirst.indexOf(cymbal.id()) + 1,
                offered.get(cymbal.id()),
                sides.getOrDefault(cymbal.id(), Map.of()).containsKey(Side.FRONT),
                pictures.getOrDefault(cymbal.id(), List.of())))
        .toList();
  }

  public ExhibitDetail exhibit(UUID id) {
    CymbalShowcase.Exhibit cymbal = require(id);
    Offer offer = offers.current().get(id);
    List<UUID> pictures = photos.of(List.of(id)).getOrDefault(id, List.of());
    Map<Side, UUID> sides = faces.of(List.of(id)).getOrDefault(id, Map.of());
    return new ExhibitDetail(
        exhibit(cymbal, null, offer, sides.containsKey(Side.FRONT), pictures),
        cymbal.alloy(),
        cymbal.weightGrams(),
        cymbal.productionYear(),
        cymbal.finish(),
        sides.containsKey(Side.BACK),
        pictures,
        offer == null ? null : offer.description(),
        offer == null ? null : offer.url());
  }

  public byte[] face(UUID id, Side side) {
    require(id);
    return faces.picture(id, side).orElseThrow(missing());
  }

  /** Only pictures that the exhibit itself shows, so guessing other ids leads nowhere. */
  public byte[] photo(UUID id, UUID mediaId, Size size) {
    require(id);
    if (!photos.of(List.of(id)).getOrDefault(id, List.of()).contains(mediaId)) {
      throw missing().get();
    }
    return photos.picture(mediaId, size);
  }

  private CymbalShowcase.Exhibit require(UUID id) {
    return shown().stream().filter(each -> each.id().equals(id)).findFirst().orElseThrow(missing());
  }

  /** Archived ones are never among them, even if a place was not freed. */
  private List<CymbalShowcase.Exhibit> shown() {
    Set<UUID> inTheCases = presence.inTheCases();
    return cymbals.inCollection().stream()
        .filter(cymbal -> inTheCases.contains(cymbal.id()))
        .toList();
  }

  private Exhibit exhibit(
      CymbalShowcase.Exhibit cymbal,
      Integer recency,
      Offer offer,
      boolean cutOut,
      List<UUID> pictures) {
    return new Exhibit(
        cymbal.id(),
        cymbal.manufacturer(),
        cymbal.productLine(),
        cymbal.model(),
        cymbal.type(),
        cymbal.diameterInches(),
        cymbal.grade(),
        availability(offer),
        offer == null || offer.price() == null
            ? null
            : new Price(
                offer.price().amount(), offer.price().currency(), rates.convert(offer.price())),
        recency,
        cutOut,
        pictures.isEmpty() ? null : pictures.getFirst());
  }

  private static Availability availability(Offer offer) {
    if (offer == null) {
      return Availability.IN_COLLECTION_NOT_FOR_SALE;
    }
    return switch (offer.state()) {
      case AVAILABLE -> Availability.AVAILABLE_FOR_PURCHASE;
      case RESERVED -> Availability.RESERVED;
      case SOLD -> Availability.SOLD;
    };
  }

  /** The same answer for everything that is not public, so that it doesn't say what exists. */
  private static Supplier<NotFoundException> missing() {
    return () -> new NotFoundException("exhibit_not_found", "This cymbal is not on show");
  }
}
