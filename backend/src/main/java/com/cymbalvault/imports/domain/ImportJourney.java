package com.cymbalvault.imports.domain;

import com.cymbalvault.imports.domain.ImportCosts.Charges;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shared.domain.Text;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

/**
 * One cymbal bought on eBay, on its way through Estafeta's warehouse in Laredo to the owner. It
 * only records what the owner says has happened: nothing here pays, writes to anybody or asks
 * Estafeta.
 *
 * @param offerId the find of Gear Scout it began with, or null
 * @param expected what the quote said when it was bought. Never changed
 * @param paid what was really paid, as far as it is known
 * @param days when each step happened, from the first to the current one
 * @param cymbalId the cymbal in the vault, once it is registered
 */
public record ImportJourney(
    UUID id,
    UUID offerId,
    String name,
    String orderNumber,
    String note,
    ImportCosts expected,
    ImportCosts paid,
    Map<ImportStep, LocalDate> days,
    Numbers numbers,
    Receipt receipt,
    UUID cymbalId,
    Cancellation cancellation,
    Instant createdAt,
    long version) {

  /**
   * From Estafeta's terms: storage is free for 15 days, and after 30 a package may be destroyed.
   */
  private static final int FREE_DAYS = 15;

  private static final int DAYS_UNTIL_ABANDONED = 30;

  /** How to follow it. Each is null until it is known. */
  public record Numbers(String carrier, String tracking, String operation, String estafeta) {
    public static final Numbers NONE = new Numbers(null, null, null, null);

    public Numbers {
      carrier = Text.optional(carrier, "Carrier", 100);
      tracking = Text.optional(tracking, "Tracking number", 100);
      operation = Text.optional(operation, "Operation number", 100);
      estafeta = Text.optional(estafeta, "Estafeta's tracking number", 100);
    }

    /** What is not mentioned stays. */
    Numbers with(Numbers news) {
      return news == null
          ? this
          : new Numbers(
              news.carrier != null ? news.carrier : carrier,
              news.tracking != null ? news.tracking : tracking,
              news.operation != null ? news.operation : operation,
              news.estafeta != null ? news.estafeta : estafeta);
    }
  }

  /** Estafeta asks for eBay's receipt when there is none in the package. Mostly it doesn't. */
  public record Receipt(LocalDate askedOn, LocalDate sentOn) {
    public static final Receipt NOT_ASKED = new Receipt(null, null);

    public boolean missing() {
      return askedOn != null && sentOn == null;
    }
  }

  public record Cancellation(LocalDate on, String reason) {
    public Cancellation {
      reason = Text.optional(reason, "Reason", 500);
    }
  }

  /** Who has to do something before it can go on. */
  public enum WaitingFor {
    SELLER,
    CARRIER,
    ESTAFETA,
    OWNER,
    NOBODY
  }

  public ImportJourney {
    name = Text.required(name, "Name", 200);
    orderNumber = Text.optional(orderNumber, "Order number", 100);
    note = Text.optional(note, "Note", 2000);
    if (paid.price() == null) {
      throw new RuleViolationException("import_price_required", "Enter what you paid on eBay");
    }
    days = Collections.unmodifiableMap(new EnumMap<>(days));
  }

  public static ImportJourney start(
      UUID offerId,
      String name,
      String orderNumber,
      String note,
      ImportCosts expected,
      ImportCosts paid,
      LocalDate boughtOn,
      LocalDate latest,
      Instant now) {
    requireNotLater(boughtOn, latest);
    return new ImportJourney(
        UUID.randomUUID(),
        offerId,
        name,
        orderNumber,
        note,
        expected,
        paid.withCharges(null),
        Map.of(ImportStep.BOUGHT, boughtOn),
        Numbers.NONE,
        Receipt.NOT_ASKED,
        null,
        null,
        now,
        0);
  }

  public ImportStep step() {
    return Collections.max(days.keySet());
  }

  public boolean open() {
    return cancellation == null && step() != ImportStep.REGISTERED;
  }

  public WaitingFor waitingFor() {
    if (!open()) {
      return WaitingFor.NOBODY;
    }
    return switch (step()) {
      case BOUGHT -> WaitingFor.SELLER;
      case SHIPPED -> WaitingFor.CARRIER;
      case IN_LAREDO -> receipt.missing() ? WaitingFor.OWNER : WaitingFor.ESTAFETA;
      case CHARGED, DELIVERED -> WaitingFor.OWNER;
      case PAID, IN_MEXICO -> WaitingFor.ESTAFETA;
      case REGISTERED -> WaitingFor.NOBODY;
    };
  }

  /**
   * The last day without storage costs, or null when it is not in the warehouse. The day of arrival
   * counts as the first, which is the careful reading of the terms.
   */
  public LocalDate freeUntil() {
    return inWarehouse() ? days.get(ImportStep.IN_LAREDO).plusDays(FREE_DAYS - 1L) : null;
  }

  /** The last day to answer Estafeta before the package counts as abandoned, or null. */
  public LocalDate answerBy() {
    return inWarehouse()
        ? days.get(ImportStep.IN_LAREDO).plusDays(DAYS_UNTIL_ABANDONED - 1L)
        : null;
  }

  private boolean inWarehouse() {
    return open() && (step() == ImportStep.IN_LAREDO || step() == ImportStep.CHARGED);
  }

  /**
   * Records the next step. Registering has its own way, {@link #registered}.
   *
   * @param charges only with {@link ImportStep#CHARGED}, where it is needed
   */
  public ImportJourney advance(
      ImportStep to, LocalDate day, LocalDate latest, Numbers news, Charges charges) {
    requireOpen();
    if (to == null || to != step().next() || to == ImportStep.REGISTERED) {
      throw new ConflictException(
          "import_step_out_of_order", "This is not the next step. Reload the page");
    }
    requireDay(day, latest);
    if (receipt.missing()) {
      throw new RuleViolationException(
          "import_receipt_missing", "Say first that you have sent the receipt");
    }
    if (to == ImportStep.CHARGED
        && (charges == null
            || charges.fee() == null
            || charges.importTax() == null
            || charges.iva() == null)) {
      throw new RuleViolationException(
          "import_charges_required",
          "Enter the fee, the import tax and the IVA. 0 if there is none");
    }
    return with(
        to == ImportStep.CHARGED ? paid.withCharges(charges) : paid,
        plus(to, day),
        numbers.with(news),
        receipt,
        cymbalId,
        cancellation);
  }

  /** For a step that was recorded by mistake, with what was entered for it. */
  public ImportJourney undo() {
    requireOpen();
    ImportStep last = step();
    if (last == ImportStep.BOUGHT) {
      throw new RuleViolationException(
          "import_nothing_to_undo", "Nothing has happened since you bought it");
    }
    EnumMap<ImportStep, LocalDate> left = new EnumMap<>(days);
    left.remove(last);
    return with(
        last == ImportStep.CHARGED ? paid.withCharges(null) : paid,
        left,
        numbers,
        last == ImportStep.IN_LAREDO ? Receipt.NOT_ASKED : receipt,
        null,
        null);
  }

  public ImportJourney receiptAsked(LocalDate day, LocalDate latest) {
    requireInLaredo();
    requireDay(day, latest);
    return with(paid, days, numbers, new Receipt(day, null), null, null);
  }

  public ImportJourney receiptSent(LocalDate day, LocalDate latest) {
    requireInLaredo();
    requireNotLater(day, latest);
    if (!receipt.missing() || day.isBefore(receipt.askedOn())) {
      throw new RuleViolationException(
          "import_receipt_not_asked", "Estafeta has not asked for the receipt before that day");
    }
    return with(paid, days, numbers, new Receipt(receipt.askedOn(), day), null, null);
  }

  /** Corrects what the owner entered. What Estafeta charges can't be entered before it is known. */
  public ImportJourney edit(
      String newName, String newOrder, String newNote, ImportCosts costs, Numbers newNumbers) {
    requireOpen();
    boolean charged = days.containsKey(ImportStep.CHARGED);
    if (charged && (costs.fee() == null || costs.importTax() == null || costs.iva() == null)) {
      throw new RuleViolationException(
          "import_charges_required",
          "Enter the fee, the import tax and the IVA. 0 if there is none");
    }
    return new ImportJourney(
        id,
        offerId,
        newName,
        newOrder,
        newNote,
        expected,
        charged ? costs : costs.withCharges(null),
        days,
        newNumbers,
        receipt,
        cymbalId,
        cancellation,
        createdAt,
        version);
  }

  /** The cymbal is in the vault. Its cost has to be known completely by then. */
  public ImportJourney registered(UUID cymbal, LocalDate day, LocalDate latest) {
    requireOpen();
    if (step() != ImportStep.DELIVERED) {
      throw new ConflictException(
          "import_step_out_of_order", "This is not the next step. Reload the page");
    }
    requireDay(day, latest);
    if (!paid.complete()) {
      throw new RuleViolationException(
          "import_costs_incomplete",
          "Enter the shipping and the sales tax that eBay charged first. 0 if there was none");
    }
    return with(paid, plus(ImportStep.REGISTERED, day), numbers, receipt, cymbal, null);
  }

  /** It is not coming: refunded, returned or lost. */
  public ImportJourney cancel(LocalDate day, LocalDate latest, String reason) {
    requireOpen();
    requireDay(day, latest);
    return with(paid, days, numbers, receipt, null, new Cancellation(day, reason));
  }

  public ImportJourney reopen() {
    if (cancellation == null) {
      throw new ConflictException("import_not_cancelled", "This purchase was not cancelled");
    }
    return with(paid, days, numbers, receipt, null, null);
  }

  private Map<ImportStep, LocalDate> plus(ImportStep step, LocalDate day) {
    EnumMap<ImportStep, LocalDate> more = new EnumMap<>(days);
    more.put(step, day);
    return more;
  }

  private ImportJourney with(
      ImportCosts newPaid,
      Map<ImportStep, LocalDate> newDays,
      Numbers newNumbers,
      Receipt newReceipt,
      UUID newCymbal,
      Cancellation newCancellation) {
    return new ImportJourney(
        id,
        offerId,
        name,
        orderNumber,
        note,
        expected,
        newPaid,
        newDays,
        newNumbers,
        newReceipt,
        newCymbal,
        newCancellation,
        createdAt,
        version);
  }

  private void requireOpen() {
    if (!open()) {
      throw new ConflictException("import_closed", "This purchase is no longer on its way");
    }
  }

  private void requireInLaredo() {
    requireOpen();
    if (step() != ImportStep.IN_LAREDO) {
      throw new ConflictException(
          "import_step_out_of_order", "This is not the next step. Reload the page");
    }
  }

  private void requireDay(LocalDate day, LocalDate latest) {
    requireNotLater(day, latest);
    if (day.isBefore(days.get(step()))) {
      throw new RuleViolationException("import_day_too_early", "This day is before the last step");
    }
  }

  private static void requireNotLater(LocalDate day, LocalDate latest) {
    if (day.isAfter(latest)) {
      throw new RuleViolationException("import_day_in_future", "This day has not come yet");
    }
  }
}
