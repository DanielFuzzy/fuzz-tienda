package com.cymbalvault.imports.application;

import com.cymbalvault.acquisition.api.AcquisitionCosts;
import com.cymbalvault.acquisition.api.AcquisitionRecording;
import com.cymbalvault.acquisition.api.AcquisitionRecording.NewAcquisition;
import com.cymbalvault.collection.api.CymbalDirectory;
import com.cymbalvault.collection.api.CymbalDirectory.CymbalReference;
import com.cymbalvault.imports.application.ImportViews.ImportView;
import com.cymbalvault.imports.domain.ImportCosts;
import com.cymbalvault.imports.domain.ImportCosts.Charges;
import com.cymbalvault.imports.domain.ImportJourney;
import com.cymbalvault.imports.domain.ImportJourney.Numbers;
import com.cymbalvault.imports.domain.ImportJourneys;
import com.cymbalvault.imports.domain.ImportStep;
import com.cymbalvault.marketwatch.api.FindPurchases;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.NotFoundException;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.UnaryOperator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Follows what was bought on eBay through Laredo until it is a cymbal of the vault. */
@Service
@Transactional
public class ImportService {

  public record NewImport(
      UUID offerId,
      String name,
      String orderNumber,
      String note,
      LocalDate boughtOn,
      ImportCosts expected,
      ImportCosts paid) {}

  private final ImportJourneys journeys;
  private final FindPurchases finds;
  private final CymbalDirectory cymbals;
  private final AcquisitionRecording acquisitions;
  private final AcquisitionCosts purchases;
  private final Clock clock;

  ImportService(
      ImportJourneys journeys,
      FindPurchases finds,
      CymbalDirectory cymbals,
      AcquisitionRecording acquisitions,
      AcquisitionCosts purchases,
      Clock clock) {
    this.journeys = journeys;
    this.finds = finds;
    this.cymbals = cymbals;
    this.acquisitions = acquisitions;
    this.purchases = purchases;
    this.clock = clock;
  }

  /**
   * @param open whether to leave out what is registered or cancelled
   */
  @Transactional(readOnly = true)
  public List<ImportView> all(boolean open) {
    List<ImportJourney> found =
        journeys.findAll().stream().filter(each -> !open || each.open()).toList();
    Map<UUID, CymbalReference> names =
        cymbals.findAll(
            found.stream().map(ImportJourney::cymbalId).filter(Objects::nonNull).toList());
    return found.stream()
        .map(each ->
            ImportView.of(each, each.cymbalId() == null ? null : names.get(each.cymbalId())))
        .toList();
  }

  @Transactional(readOnly = true)
  public ImportView one(UUID id) {
    return view(load(id));
  }

  /** Also marks the find in Gear Scout as purchased. */
  public UUID start(NewImport purchase) {
    if (purchase.boughtOn() == null || purchase.paid() == null) {
      throw new RuleViolationException(
          "import_price_required", "Enter what you paid on eBay and when");
    }
    ImportJourney journey =
        ImportJourney.start(
            purchase.offerId(),
            purchase.name(),
            purchase.orderNumber(),
            purchase.note(),
            purchase.expected() == null ? NOTHING_EXPECTED : purchase.expected(),
            purchase.paid(),
            purchase.boughtOn(),
            latest(),
            clock.instant());
    if (purchase.offerId() != null) {
      finds.bought(purchase.offerId());
    }
    journeys.add(journey);
    return journey.id();
  }

  private static final ImportCosts NOTHING_EXPECTED =
      new ImportCosts(null, null, null, null, null, null, null);

  public void advance(
      UUID id, long version, ImportStep to, LocalDate day, Numbers numbers, Charges charges) {
    change(id, version, each -> each.advance(to, day, latest(), numbers, charges));
  }

  public void undo(UUID id, long version) {
    change(id, version, ImportJourney::undo);
  }

  public void receiptAsked(UUID id, long version, LocalDate day) {
    change(id, version, each -> each.receiptAsked(day, latest()));
  }

  public void receiptSent(UUID id, long version, LocalDate day) {
    change(id, version, each -> each.receiptSent(day, latest()));
  }

  public void edit(
      UUID id,
      long version,
      String name,
      String orderNumber,
      String note,
      ImportCosts paid,
      Numbers numbers) {
    change(id, version, each -> each.edit(name, orderNumber, note, paid, numbers));
  }

  public void cancel(UUID id, long version, LocalDate day, String reason) {
    change(id, version, each -> each.cancel(day, latest(), reason));
  }

  public void reopen(UUID id, long version) {
    change(id, version, ImportJourney::reopen);
  }

  /**
   * Ends the way with the cymbal of the vault, and records there what it really cost.
   *
   * @param onlyLink for a cymbal whose purchase is recorded already, so that it isn't counted twice
   */
  public void register(UUID id, long version, UUID cymbalId, LocalDate day, boolean onlyLink) {
    change(id, version, each -> each.registered(cymbalId, day, latest()));
    ImportJourney journey = load(id);
    if (onlyLink) {
      if (cymbals.find(cymbalId).isEmpty()) {
        throw new NotFoundException("cymbal_not_found", "Cymbal not found");
      }
      return;
    }
    if (!purchases.purchasesOf(cymbalId, ImportCosts.CURRENCY).isEmpty()) {
      throw new ConflictException(
          "import_purchase_exists",
          "This cymbal already has a purchase. Only link it, and correct the cost there if needed");
    }
    ImportCosts paid = journey.paid();
    acquisitions.record(
        cymbalId,
        new NewAcquisition(
            "EBAY",
            null,
            journey.days().get(ImportStep.BOUGHT),
            ImportCosts.CURRENCY,
            paid.price(),
            paid.shipping(),
            paid.salesTax().add(paid.toEstafeta()),
            null,
            null,
            null,
            breakdown(journey),
            null));
  }

  /** What the one amount for fees and taxes is made of, for whoever looks at the purchase later. */
  private static String breakdown(ImportJourney journey) {
    ImportCosts paid = journey.paid();
    BigDecimal other = paid.other();
    return "Estafeta, USD: sales tax %s, fee %s, import tax %s, IVA %s%s%s"
        .formatted(
            paid.salesTax(),
            paid.fee(),
            paid.importTax(),
            paid.iva(),
            other == null ? "" : ", other " + other,
            journey.orderNumber() == null ? "" : ". eBay order " + journey.orderNumber());
  }

  private void change(UUID id, long version, UnaryOperator<ImportJourney> change) {
    ImportJourney journey = load(id);
    if (journey.version() != version) {
      throw new ConflictException(
          "stale_version", "This purchase was changed in the meantime. Reload the page");
    }
    journeys.save(change.apply(journey));
  }

  private ImportView view(ImportJourney journey) {
    return ImportView.of(
        journey, journey.cymbalId() == null ? null : cymbals.find(journey.cymbalId()).orElse(null));
  }

  private ImportJourney load(UUID id) {
    return journeys
        .find(id)
        .orElseThrow(() -> new NotFoundException("import_not_found", "Unknown purchase"));
  }

  /** The owner's day can be one ahead of the server's. */
  private LocalDate latest() {
    return LocalDate.now(clock).plusDays(1);
  }
}
