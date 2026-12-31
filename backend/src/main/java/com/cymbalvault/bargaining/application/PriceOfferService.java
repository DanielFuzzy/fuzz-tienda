package com.cymbalvault.bargaining.application;

import com.cymbalvault.access.api.AccountDirectory;
import com.cymbalvault.access.api.AccountDirectory.Person;
import com.cymbalvault.bargaining.api.AgreedPrices;
import com.cymbalvault.bargaining.application.OfferViews.ClientOffer;
import com.cymbalvault.bargaining.application.OfferViews.Openness;
import com.cymbalvault.bargaining.application.OfferViews.Rules;
import com.cymbalvault.bargaining.application.OfferViews.ShopOffer;
import com.cymbalvault.bargaining.domain.OfferRules;
import com.cymbalvault.bargaining.domain.OfferState;
import com.cymbalvault.bargaining.domain.PriceOffer;
import com.cymbalvault.bargaining.domain.PriceOffers;
import com.cymbalvault.email.api.ShopEmail;
import com.cymbalvault.email.api.ShopEmail.Bargain;
import com.cymbalvault.email.api.ShopEmail.Recipient;
import com.cymbalvault.email.api.ShopEmails;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.showroom.api.ShopWindow;
import com.cymbalvault.showroom.api.ShopWindow.ForSale;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Clients propose a price for a used cymbal, and the shop takes it, says no or names its own (ADR
 * 0061). Off until an admin switches it on. Nothing is paid here: the checkout asks for the agreed
 * price, and without it the shop and the client settle the rest themselves.
 */
@Service
public class PriceOfferService implements AgreedPrices {

  /** Where the shop is, for the days that the emails name. */
  static final ZoneId SHOP_ZONE = ZoneId.of("America/Mexico_City");

  private static final String CLIENT_PAGE = "/catalogo/ofertas";
  private static final String ADMIN_PAGE = "/offers";

  private final PriceOffers offers;
  private final ShopWindow window;
  private final AccountDirectory people;
  private final ShopEmails emails;
  private final Clock clock;
  private final String publicUrl;

  PriceOfferService(
      PriceOffers offers,
      ShopWindow window,
      AccountDirectory people,
      ShopEmails emails,
      Clock clock,
      @Value("${cymbal-vault.public-url}") String publicUrl) {
    this.offers = offers;
    this.window = window;
    this.people = people;
    this.emails = emails;
    this.clock = clock;
    this.publicUrl = publicUrl.strip().replaceAll("/+$", "");
  }

  // Visitors

  @Transactional(readOnly = true)
  public Openness openness(UUID cymbalId) {
    boolean open = takesOffers(cymbalId).isPresent();
    return new Openness(open, OfferRules.ANSWER_WITHIN.toDays());
  }

  // Clients

  @Transactional
  public List<ClientOffer> mine(UUID accountId) {
    runOut();
    return offers.ofAccount(accountId).stream().map(ClientOffer::of).toList();
  }

  @Transactional
  public ClientOffer make(UUID accountId, UUID cymbalId, BigDecimal amount, String message) {
    runOut();
    OfferRules rules = offers.rules();
    if (!rules.enabled()) {
      throw new RuleViolationException("offers_off", "The shop doesn't take offers right now");
    }
    if (offers.fixed(cymbalId)) {
      throw new RuleViolationException("offers_fixed", "This cymbal has a fixed price");
    }
    ForSale cymbal = window.forSale(cymbalId).orElseThrow(PriceOfferService::notForSale);
    for (PriceOffer earlier : offers.ofAccount(accountId)) {
      if (earlier.cymbalId().equals(cymbalId) && earlier.state().open()) {
        throw new ConflictException(
            "offer_open", "You have an offer on this cymbal already. Wait for the answer");
      }
    }
    if (offers.countOf(accountId, cymbalId) >= OfferRules.TRIES_PER_CYMBAL) {
      throw new RuleViolationException(
          "offer_tries_used",
          "You made " + OfferRules.TRIES_PER_CYMBAL + " offers on this cymbal already");
    }
    if (offers.openOf(accountId) >= OfferRules.OPEN_AT_ONCE) {
      throw new RuleViolationException(
          "offers_too_many", "You have many offers waiting already. Wait for their answers");
    }
    Person client = people.person(accountId).orElseThrow(PriceOfferService::unknown);
    PriceOffer offer =
        PriceOffer.make(
            UUID.randomUUID(),
            accountId,
            cymbalId,
            cymbal.name(),
            cymbal.price(),
            cymbal.currency(),
            amount,
            message,
            rules,
            clock.instant());
    offers.add(offer);
    for (Recipient shop : shop()) {
      emails.sendSoon(
          new ShopEmail.OfferReceived(shop, bargain(offer, ADMIN_PAGE), recipient(client)));
    }
    return ClientOffer.of(offers.byId(offer.id()).orElseThrow(PriceOfferService::missing));
  }

  /** Takes the shop's price. */
  @Transactional
  public ClientOffer takeCounter(UUID accountId, UUID offerId) {
    runOut();
    PriceOffer offer = ownOffer(accountId, offerId);
    if (offer.state() == OfferState.COUNTERED) {
      window.forSale(offer.cymbalId()).orElseThrow(PriceOfferService::notForSale);
      requireNoOtherAgreement(offer);
    }
    PriceOffer taken = save(offer.takeCounter(clock.instant()));
    Recipient client = people.person(accountId).map(PriceOfferService::recipient).orElse(gone());
    for (Recipient shop : shop()) {
      emails.sendSoon(new ShopEmail.CounterTaken(shop, bargain(taken, ADMIN_PAGE), client));
    }
    return ClientOffer.of(taken);
  }

  /** Takes an offer back, or turns down the shop's price. */
  @Transactional
  public ClientOffer withdraw(UUID accountId, UUID offerId) {
    runOut();
    return ClientOffer.of(save(ownOffer(accountId, offerId).withdraw(clock.instant())));
  }

  // Admins

  @Transactional
  public List<ShopOffer> all(boolean openOnly) {
    runOut();
    List<PriceOffer> found = offers.all(openOnly, 500);
    Set<UUID> fixed =
        offers.fixedAmong(found.stream().map(PriceOffer::cymbalId).collect(Collectors.toSet()));
    Map<UUID, Optional<Person>> clients =
        found.stream()
            .map(PriceOffer::accountId)
            .distinct()
            .collect(Collectors.toMap(Function.identity(), people::person));
    return found.stream()
        .map(offer -> shopOffer(offer, clients.get(offer.accountId()), fixed))
        .toList();
  }

  @Transactional
  public void accept(UUID offerId, int version, String note, String by) {
    runOut();
    PriceOffer offer = current(offerId, version);
    if (offer.state() == OfferState.PENDING) {
      window.forSale(offer.cymbalId()).orElseThrow(PriceOfferService::notForSale);
      requireNoOtherAgreement(offer);
    }
    PriceOffer accepted = save(offer.accept(by, note, clock.instant()));
    tellClient(accepted, ShopEmail.OfferAccepted::new);
  }

  @Transactional
  public void decline(UUID offerId, int version, String note, String by) {
    runOut();
    PriceOffer declined = save(current(offerId, version).decline(by, note, clock.instant()));
    tellClient(declined, ShopEmail.OfferDeclined::new);
  }

  @Transactional
  public void counter(UUID offerId, int version, BigDecimal price, String note, String by) {
    runOut();
    PriceOffer offer = current(offerId, version);
    PriceOffer countered = save(offer.counter(price, by, note, clock.instant()));
    tellClient(countered, ShopEmail.OfferCountered::new);
  }

  @Transactional(readOnly = true)
  public Rules rules() {
    return Rules.of(offers.rules());
  }

  @Transactional
  public Rules changeRules(boolean enabled, int minimumPercent, String by) {
    OfferRules rules = new OfferRules(enabled, minimumPercent);
    offers.saveRules(rules, by, clock.instant());
    return Rules.of(rules);
  }

  @Transactional(readOnly = true)
  public boolean fixedPrice(UUID cymbalId) {
    return offers.fixed(cymbalId);
  }

  /** A cymbal with a fixed price takes no new offers. Those that wait stay as they are. */
  @Transactional
  public void fixPrice(UUID cymbalId, boolean fixed, String by) {
    if (fixed) {
      offers.fix(cymbalId, by, clock.instant());
    } else {
      offers.unfix(cymbalId);
    }
  }

  // Others

  @Override
  @Transactional
  public Optional<Agreed> agreedFor(UUID accountId, UUID cymbalId) {
    runOut();
    Optional<PriceOffer> agreed =
        offers.agreedOn(cymbalId).filter(offer -> offer.accountId().equals(accountId));
    if (agreed.isEmpty()) {
      return Optional.empty();
    }
    PriceOffer offer = agreed.get();
    return Optional.of(new Agreed(offer.id(), offer.agreed(), offer.currency(), offer.expiresAt()));
  }

  @Override
  @Transactional
  public void bought(UUID accountId, Set<UUID> cymbalIds) {
    for (UUID cymbalId : cymbalIds) {
      offers
          .agreedOn(cymbalId)
          .filter(offer -> offer.accountId().equals(accountId))
          .ifPresent(offer -> offers.update(offer.buy(clock.instant())));
    }
  }

  @Transactional
  public void forget(UUID accountId) {
    offers.forget(accountId);
  }

  // Inside

  /** Whatever waited too long closes before anything is read or changed. */
  private void runOut() {
    for (PriceOffer offer : offers.due(clock.instant())) {
      offers.update(offer.runOut());
    }
  }

  private Optional<ForSale> takesOffers(UUID cymbalId) {
    if (!offers.rules().enabled() || offers.fixed(cymbalId)) {
      return Optional.empty();
    }
    return window.forSale(cymbalId);
  }

  private void requireNoOtherAgreement(PriceOffer offer) {
    Optional<PriceOffer> agreed = offers.agreedOn(offer.cymbalId());
    if (agreed.isPresent() && !agreed.get().id().equals(offer.id())) {
      throw new ConflictException(
          "cymbal_agreed", "This cymbal has an agreed price with somebody else already");
    }
  }

  private PriceOffer ownOffer(UUID accountId, UUID offerId) {
    return offers
        .byId(offerId)
        .filter(offer -> offer.accountId().equals(accountId))
        .orElseThrow(PriceOfferService::missing);
  }

  private PriceOffer current(UUID offerId, int version) {
    PriceOffer offer = offers.byId(offerId).orElseThrow(PriceOfferService::missing);
    if (offer.version() != version) {
      throw changed();
    }
    return offer;
  }

  private PriceOffer save(PriceOffer offer) {
    if (!offers.update(offer)) {
      throw changed();
    }
    return offers.byId(offer.id()).orElseThrow(PriceOfferService::missing);
  }

  private void tellClient(PriceOffer offer, ClientEmail email) {
    Optional<Person> client = people.person(offer.accountId());
    if (client.isPresent()) {
      emails.sendSoon(email.of(recipient(client.get()), bargain(offer, CLIENT_PAGE)));
    }
  }

  /** The shop's own inbox, or else every admin. */
  private List<Recipient> shop() {
    String inbox = emails.shopInbox();
    if (!inbox.isBlank()) {
      return List.of(new Recipient(inbox, "", "es"));
    }
    return people.admins().stream()
        .filter(admin -> !admin.email().isBlank())
        .map(PriceOfferService::recipient)
        .toList();
  }

  private Bargain bargain(PriceOffer offer, String page) {
    String note = offer.state() == OfferState.PENDING ? offer.message() : offer.reply();
    return new Bargain(
        offer.cymbalName(),
        offer.asked(),
        offer.amount(),
        offer.counter(),
        offer.agreed(),
        offer.currency(),
        LocalDate.ofInstant(offer.expiresAt(), SHOP_ZONE),
        note == null ? "" : note,
        publicUrl + page);
  }

  private static ShopOffer shopOffer(PriceOffer offer, Optional<Person> client, Set<UUID> fixed) {
    return new ShopOffer(
        offer.id(),
        offer.cymbalId(),
        offer.cymbalName(),
        offer.asked(),
        offer.currency(),
        offer.amount(),
        offer.message(),
        offer.state(),
        offer.counter(),
        offer.reply(),
        offer.agreed(),
        offer.createdAt(),
        offer.answeredAt(),
        offer.answeredBy(),
        offer.expiresAt(),
        client.map(Person::name).orElse(""),
        client.map(Person::email).orElse(""),
        fixed.contains(offer.cymbalId()),
        offer.version());
  }

  private static Recipient recipient(Person person) {
    return new Recipient(person.email(), person.name(), person.language());
  }

  private static Recipient gone() {
    return new Recipient("", "", "es");
  }

  private static ConflictException changed() {
    return new ConflictException(
        "offer_changed", "This offer was changed in the meantime. Reload the page");
  }

  private static ConflictException notForSale() {
    return new ConflictException("cymbal_not_for_sale", "This cymbal can't be bought right now");
  }

  private static NotFoundException missing() {
    return new NotFoundException("offer_unknown", "There is no such offer");
  }

  private static NotFoundException unknown() {
    return new NotFoundException("account_unknown", "This account doesn't exist");
  }

  /** One of the emails that tell the client what the shop answered. */
  @FunctionalInterface
  private interface ClientEmail {
    ShopEmail of(Recipient to, Bargain offer);
  }
}
