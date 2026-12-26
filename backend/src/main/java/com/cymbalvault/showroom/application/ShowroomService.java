package com.cymbalvault.showroom.application;

import com.cymbalvault.acquisition.api.CymbalDeliveries;
import com.cymbalvault.acquisition.api.CymbalDeliveries.Expected;
import com.cymbalvault.collection.api.CymbalShowcase;
import com.cymbalvault.media.api.ShowroomPhotos;
import com.cymbalvault.media.api.ShowroomPhotos.Size;
import com.cymbalvault.sales.api.SaleOffers;
import com.cymbalvault.sales.api.SaleOffers.Offer;
import com.cymbalvault.sales.api.SaleOffers.State;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.showroom.application.ShowroomViews.Availability;
import com.cymbalvault.showroom.application.ShowroomViews.Exhibit;
import com.cymbalvault.showroom.application.ShowroomViews.ExhibitDetail;
import com.cymbalvault.showroom.application.ShowroomViews.Price;
import com.cymbalvault.studio.api.CymbalFaces;
import com.cymbalvault.studio.api.CymbalFaces.Side;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;

/**
 * The collection as visitors see it. Every cymbal the owner has is part of it, for sale or not. One
 * that is still on its way joins once the owner offers it. It only reads, and it knows nothing
 * about storage.
 */
@Service
public class ShowroomService {

  private final CymbalShowcase cymbals;
  private final SaleOffers offers;
  private final CymbalDeliveries deliveries;
  private final ShowroomPhotos photos;
  private final CymbalFaces faces;

  ShowroomService(
      CymbalShowcase cymbals,
      SaleOffers offers,
      CymbalDeliveries deliveries,
      ShowroomPhotos photos,
      CymbalFaces faces) {
    this.cymbals = cymbals;
    this.offers = offers;
    this.deliveries = deliveries;
    this.photos = photos;
    this.faces = faces;
  }

  public List<Exhibit> exhibits() {
    Map<UUID, Offer> offered = offers.current();
    List<CymbalShowcase.Exhibit> shown = shown(offered);
    List<UUID> ids = shown.stream().map(CymbalShowcase.Exhibit::id).toList();
    Map<UUID, Expected> expected = deliveries.onTheirWay();
    Map<UUID, List<UUID>> pictures = photos.of(ids);
    Map<UUID, Map<Side, UUID>> sides = faces.of(ids);
    return shown.stream()
        .map(cymbal ->
            exhibit(
                cymbal,
                offered.get(cymbal.id()),
                expected.get(cymbal.id()),
                sides.getOrDefault(cymbal.id(), Map.of()).containsKey(Side.FRONT),
                pictures.getOrDefault(cymbal.id(), List.of())))
        .toList();
  }

  public ExhibitDetail exhibit(UUID id) {
    Map<UUID, Offer> offered = offers.current();
    CymbalShowcase.Exhibit cymbal = require(id, offered);
    Offer offer = offered.get(id);
    List<UUID> pictures = photos.of(List.of(id)).getOrDefault(id, List.of());
    Map<Side, UUID> sides = faces.of(List.of(id)).getOrDefault(id, Map.of());
    return new ExhibitDetail(
        exhibit(
            cymbal,
            offer,
            deliveries.onTheirWay().get(id),
            sides.containsKey(Side.FRONT),
            pictures),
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
    require(id, offers.current());
    return faces.picture(id, side).orElseThrow(missing());
  }

  /** Only pictures that the exhibit itself shows, so guessing other ids leads nowhere. */
  public byte[] photo(UUID id, UUID mediaId, Size size) {
    require(id, offers.current());
    if (!photos.of(List.of(id)).getOrDefault(id, List.of()).contains(mediaId)) {
      throw missing().get();
    }
    return photos.picture(mediaId, size);
  }

  private CymbalShowcase.Exhibit require(UUID id, Map<UUID, Offer> offered) {
    return shown(offered).stream()
        .filter(each -> each.id().equals(id))
        .findFirst()
        .orElseThrow(missing());
  }

  private List<CymbalShowcase.Exhibit> shown(Map<UUID, Offer> offered) {
    Map<UUID, Expected> expected = deliveries.onTheirWay();
    return cymbals.inCollection().stream()
        .filter(cymbal -> {
          Offer offer = offered.get(cymbal.id());
          return offer == null ? !expected.containsKey(cymbal.id()) : offer.state() != State.SOLD;
        })
        .toList();
  }

  private static Exhibit exhibit(
      CymbalShowcase.Exhibit cymbal,
      Offer offer,
      Expected expected,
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
            : new Price(offer.price().amount(), offer.price().currency()),
        expected != null,
        expected == null ? null : expected.by(),
        cutOut,
        pictures.isEmpty() ? null : pictures.getFirst());
  }

  private static Availability availability(Offer offer) {
    if (offer == null) {
      return Availability.IN_COLLECTION_NOT_FOR_SALE;
    }
    return offer.state() == State.RESERVED
        ? Availability.RESERVED
        : Availability.AVAILABLE_FOR_PURCHASE;
  }

  /** The same answer for everything that is not public, so that it doesn't say what exists. */
  private static Supplier<NotFoundException> missing() {
    return () -> new NotFoundException("exhibit_not_found", "This cymbal is not on show");
  }
}
