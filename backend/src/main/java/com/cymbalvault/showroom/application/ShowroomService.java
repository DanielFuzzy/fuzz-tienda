package com.cymbalvault.showroom.application;

import com.cymbalvault.collection.api.CymbalShowcase;
import com.cymbalvault.media.api.ShowroomPhotos;
import com.cymbalvault.media.api.ShowroomPhotos.Size;
import com.cymbalvault.pricing.api.ApprovedPrices;
import com.cymbalvault.sales.api.SaleOffers;
import com.cymbalvault.sales.api.SaleOffers.Offer;
import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.showroom.api.ShopWindow;
import com.cymbalvault.showroom.application.ShowroomViews.Asked;
import com.cymbalvault.showroom.application.ShowroomViews.Availability;
import com.cymbalvault.showroom.application.ShowroomViews.Defect;
import com.cymbalvault.showroom.application.ShowroomViews.Exhibit;
import com.cymbalvault.showroom.application.ShowroomViews.ExhibitDetail;
import com.cymbalvault.showroom.application.ShowroomViews.Price;
import com.cymbalvault.showroom.application.ShowroomViews.Selling;
import com.cymbalvault.showroom.application.ShowroomViews.Sound;
import com.cymbalvault.showroom.application.ShowroomViews.Stage;
import com.cymbalvault.sounds.api.ApprovedSounds;
import com.cymbalvault.storage.api.StoredCymbalPresence;
import com.cymbalvault.studio.api.CymbalFaces;
import com.cymbalvault.studio.api.CymbalFaces.Side;
import com.cymbalvault.studio.api.PublishedShoots;
import com.cymbalvault.studio.api.PublishedShoots.File;
import com.cymbalvault.studio.api.PublishedShoots.Shot;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

/**
 * The collection as visitors see it: every cymbal that stands in the two flight cases right now,
 * for sale or not. Being there decides whether one is shown, and the sales only how. It only reads,
 * and it never learns where in the cases a cymbal stands.
 */
@Service
public class ShowroomService implements ShopWindow {

  /** A stick strikes the front. */
  /** The first of these is where recordings are played. */
  private static final List<String> STAGES = List.of("PLAYING", "HERO", "ALTERNATE");

  private final StoredCymbalPresence presence;
  private final CymbalShowcase cymbals;
  private final SaleOffers offers;
  private final ApprovedPrices approved;
  private final ShowroomPhotos photos;
  private final CymbalFaces faces;
  private final PublishedShoots shoots;
  private final ApprovedSounds sounds;
  private final ShopContact contact;
  private final ShopRates rates;

  ShowroomService(
      StoredCymbalPresence presence,
      CymbalShowcase cymbals,
      SaleOffers offers,
      ApprovedPrices approved,
      ShowroomPhotos photos,
      CymbalFaces faces,
      PublishedShoots shoots,
      ApprovedSounds sounds,
      ShopContact contact,
      ShopRates rates) {
    this.presence = presence;
    this.cymbals = cymbals;
    this.offers = offers;
    this.approved = approved;
    this.photos = photos;
    this.faces = faces;
    this.shoots = shoots;
    this.sounds = sounds;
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
    Map<UUID, Money> prices = approved.inMexico(ids);
    Map<UUID, List<UUID>> pictures = pictures(ids, shoots.of(ids));
    Map<UUID, Map<Side, UUID>> sides = faces.of(ids);
    return shown.stream()
        .map(cymbal ->
            exhibit(
                cymbal,
                newestFirst.indexOf(cymbal.id()) + 1,
                offered.get(cymbal.id()),
                prices.get(cymbal.id()),
                sides.getOrDefault(cymbal.id(), Map.of()).containsKey(Side.FRONT),
                pictures.getOrDefault(cymbal.id(), List.of())))
        .toList();
  }

  /** By the same rules as in the shop, but wherever a cymbal is kept. Only for admins. */
  public List<Selling> selling() {
    List<UUID> ids = cymbals.inCollection().stream().map(CymbalShowcase.Exhibit::id).toList();
    Map<UUID, Offer> offered = offers.current();
    Map<UUID, Money> prices = approved.inMexico(ids);
    return ids.stream()
        .map(id -> {
          Offer offer = offered.get(id);
          Money price = priceOf(offer, prices.get(id));
          return new Selling(
              id,
              availability(offer),
              price == null ? null : new Asked(price.amount(), price.currency()));
        })
        .toList();
  }

  public ExhibitDetail exhibit(UUID id) {
    CymbalShowcase.Exhibit cymbal = require(id);
    Offer offer = offers.current().get(id);
    Money price = approved.inMexico(List.of(id)).get(id);
    Map<UUID, List<Shot>> shots = shoots.of(List.of(id));
    List<UUID> pictures = pictures(List.of(id), shots).getOrDefault(id, List.of());
    Map<Side, UUID> sides = faces.of(List.of(id)).getOrDefault(id, Map.of());
    return new ExhibitDetail(
        exhibit(cymbal, null, offer, price, sides.containsKey(Side.FRONT), pictures),
        cymbal.alloy(),
        cymbal.weightGrams(),
        cymbal.productionYear(),
        cymbal.finish(),
        sides.containsKey(Side.BACK),
        pictures,
        stage(shots.getOrDefault(id, List.of())),
        sounds.of(id).stream()
            .map(each ->
                new Sound(
                    each.id(),
                    each.key(),
                    each.label(),
                    each.x(),
                    each.y(),
                    each.seconds(),
                    each.peaks()))
            .toList(),
        offer == null ? null : offer.description(),
        offer == null ? null : offer.url(),
        cymbals.defectsOf(id).stream()
            .map(each -> new Defect(each.type(), each.description()))
            .toList());
  }

  /** Only what has the button for the cart, with the price that visitors see. */
  @Override
  public Optional<ForSale> forSale(UUID cymbalId) {
    Optional<CymbalShowcase.Exhibit> cymbal =
        shown().stream().filter(each -> each.id().equals(cymbalId)).findFirst();
    Offer offer = offers.current().get(cymbalId);
    if (cymbal.isEmpty() || offer == null || offer.state() != SaleOffers.State.AVAILABLE) {
      return Optional.empty();
    }
    Money price = priceOf(offer, approved.inMexico(List.of(cymbalId)).get(cymbalId));
    if (price == null) {
      return Optional.empty();
    }
    String name = nameOf(cymbal.get());
    return Optional.of(new ForSale(cymbalId, name, price.amount(), price.currency()));
  }

  /** As the shop writes it: brand, line, model and size. */
  static String nameOf(CymbalShowcase.Exhibit cymbal) {
    String name =
        Stream.of(cymbal.manufacturer(), cymbal.productLine(), cymbal.model())
            .filter(part -> part != null && !part.isBlank())
            .map(String::strip)
            .collect(Collectors.joining(" "));
    BigDecimal size = cymbal.diameterInches();
    return size == null ? name : name + " " + size.stripTrailingZeros().toPlainString() + "\"";
  }

  public byte[] face(UUID id, Side side) {
    require(id);
    return faces.picture(id, side).orElseThrow(missing());
  }

  /** Only pictures that the exhibit itself shows, so guessing other ids leads nowhere. */
  public byte[] photo(UUID id, UUID mediaId, Size size) {
    require(id);
    if (shot(id, mediaId).isPresent()) {
      return shoots.file(id, mediaId, size == Size.SMALL ? File.SMALL : File.LARGE);
    }
    if (!photos.of(List.of(id)).getOrDefault(id, List.of()).contains(mediaId)) {
      throw missing().get();
    }
    return photos.picture(mediaId, size);
  }

  /** The room of a picture without the cymbal, or the cymbal without the room. */
  public byte[] layer(UUID id, UUID shotId, File layer) {
    require(id);
    if (shot(id, shotId).filter(shot -> shot.box() != null).isEmpty()) {
      throw missing().get();
    }
    return shoots.file(id, shotId, layer);
  }

  /** An MP3 of an approved recording. */
  public byte[] sound(UUID id, UUID soundId) {
    require(id);
    if (sounds.of(id).stream().noneMatch(each -> each.id().equals(soundId))) {
      throw missing().get();
    }
    return sounds.file(id, soundId);
  }

  private Optional<Shot> shot(UUID id, UUID shotId) {
    return shoots.of(List.of(id)).getOrDefault(id, List.of()).stream()
        .filter(shot -> shot.id().equals(shotId))
        .findFirst();
  }

  /** The photoshoot first. A photo that one of its pictures was made from is replaced by it. */
  private Map<UUID, List<UUID>> pictures(List<UUID> ids, Map<UUID, List<Shot>> shots) {
    Map<UUID, List<UUID>> all = new HashMap<>(photos.of(ids));
    shots.forEach((cymbal, every) -> {
      List<Shot> own =
          every.stream().filter(shot -> !shot.role().equals(STAGES.getFirst())).toList();
      Set<UUID> improved = own.stream().map(Shot::mediaId).collect(Collectors.toSet());
      all.merge(
          cymbal,
          own.stream().map(Shot::id).toList(),
          (plain, made) ->
              Stream.concat(
                      made.stream(), plain.stream().filter(photo -> !improved.contains(photo)))
                  .toList());
    });
    return all;
  }

  private static Stage stage(List<Shot> shots) {
    return shots.stream()
        .filter(shot -> STAGES.contains(shot.role()) && shot.box() != null)
        .min(Comparator.comparing(shot -> STAGES.indexOf(shot.role())))
        .map(shot ->
            new Stage(
                shot.id(),
                shot.box().x(),
                shot.box().y(),
                shot.box().width(),
                shot.box().height(),
                shot.rim()))
        .orElse(null);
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
      Money approvedPrice,
      boolean cutOut,
      List<UUID> pictures) {
    Money price = priceOf(offer, approvedPrice);
    return new Exhibit(
        cymbal.id(),
        cymbal.manufacturer(),
        cymbal.productLine(),
        cymbal.model(),
        cymbal.type(),
        cymbal.diameterInches(),
        cymbal.grade(),
        availability(offer),
        price == null ? null : new Price(price.amount(), price.currency(), rates.convert(price)),
        recency,
        cutOut,
        pictures.isEmpty() ? null : pictures.getFirst());
  }

  /**
   * The price of the listing wins, because it is what buyers pay. Without one, the price that the
   * owner approved is shown. Whatever is reserved or sold has none.
   */
  private static Money priceOf(Offer offer, Money approvedPrice) {
    if (offer != null && offer.price() != null) {
      return offer.price();
    }
    return offer == null || offer.state() == SaleOffers.State.AVAILABLE ? approvedPrice : null;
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
