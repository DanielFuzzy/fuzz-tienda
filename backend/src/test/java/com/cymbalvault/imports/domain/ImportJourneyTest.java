package com.cymbalvault.imports.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.imports.domain.ImportCosts.Charges;
import com.cymbalvault.imports.domain.ImportJourney.Numbers;
import com.cymbalvault.imports.domain.ImportJourney.WaitingFor;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The numbers are those of the Planet Z that showed the mistake in the import tax (#143). */
class ImportJourneyTest {

  private static final LocalDate FIRST = LocalDate.of(2027, 1, 2);
  private static final LocalDate LATEST = LocalDate.of(2027, 3, 1);
  private static final ImportCosts QUOTE =
      new ImportCosts(
          usd("49.95"), usd("14.95"), usd("5.35"), usd("13"), usd("0"), usd("2.08"), null);
  private static final ImportCosts EBAY =
      new ImportCosts(usd("49.95"), usd("14.95"), usd("5.35"), null, null, null, null);
  private static final Charges CHARGES = new Charges(usd("13"), usd("0"), usd("2.08"), null);

  @Test
  void goesFromTheSellerToTheVaultAndSaysWhoseTurnItIs() {
    ImportJourney journey = bought();
    assertThat(journey.waitingFor()).isEqualTo(WaitingFor.SELLER);
    assertThat(journey.paid().toEbay()).isEqualByComparingTo("70.25");
    assertThat(journey.paid().toEstafeta()).isNull();
    assertThat(journey.paid().complete()).isFalse();

    journey = journey.advance(ImportStep.SHIPPED, FIRST, LATEST, parcel("USPS", "94"), null);
    assertThat(journey.waitingFor()).isEqualTo(WaitingFor.CARRIER);
    journey = next(journey, ImportStep.IN_LAREDO, 5);
    assertThat(journey.waitingFor()).isEqualTo(WaitingFor.ESTAFETA);
    journey = journey.advance(ImportStep.CHARGED, day(6), LATEST, null, CHARGES);
    assertThat(journey.waitingFor()).isEqualTo(WaitingFor.OWNER);
    assertThat(journey.paid().toEstafeta()).isEqualByComparingTo("15.08");
    assertThat(journey.paid().total()).isEqualByComparingTo("85.33");
    assertThat(journey.paid().complete()).isTrue();
    journey = next(journey, ImportStep.PAID, 6);
    journey = next(journey, ImportStep.IN_MEXICO, 9);
    assertThat(journey.waitingFor()).isEqualTo(WaitingFor.ESTAFETA);
    journey = next(journey, ImportStep.DELIVERED, 12);
    assertThat(journey.waitingFor()).isEqualTo(WaitingFor.OWNER);

    journey = journey.registered(UUID.randomUUID(), day(12), LATEST);
    assertThat(journey.open()).isFalse();
    assertThat(journey.waitingFor()).isEqualTo(WaitingFor.NOBODY);
    assertThat(journey.numbers().tracking()).as("kept from the first parcel").isEqualTo("94");
    assertThat(journey.expected()).isEqualTo(QUOTE);
  }

  @Test
  void noStepIsLeftOutOrDatedWrongly() {
    ImportJourney journey = bought();
    assertThatThrownBy(() -> next(journey, ImportStep.IN_LAREDO, 2))
        .isInstanceOf(ConflictException.class);
    assertThatThrownBy(() -> next(journey, ImportStep.SHIPPED, -1))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> next(journey, ImportStep.SHIPPED, 400))
        .isInstanceOf(RuleViolationException.class);
  }

  @Test
  void estafetasChargesAreNeededAndNeverTakenForZero() {
    ImportJourney journey = inLaredo();
    assertThatThrownBy(() -> next(journey, ImportStep.CHARGED, 6))
        .isInstanceOf(RuleViolationException.class);
    Charges withoutIva = new Charges(usd("13"), usd("0"), null, null);
    assertThatThrownBy(() -> journey.advance(ImportStep.CHARGED, day(6), LATEST, null, withoutIva))
        .isInstanceOf(RuleViolationException.class);
  }

  @Test
  void aMissingReceiptIsTheOwnersTurnAndHoldsEverythingUp() {
    ImportJourney asked = inLaredo().receiptAsked(day(6), LATEST);
    assertThat(asked.waitingFor()).isEqualTo(WaitingFor.OWNER);
    assertThatThrownBy(() -> asked.advance(ImportStep.CHARGED, day(7), LATEST, null, CHARGES))
        .isInstanceOf(RuleViolationException.class);

    ImportJourney sent = asked.receiptSent(day(7), LATEST);
    assertThat(sent.waitingFor()).isEqualTo(WaitingFor.ESTAFETA);
    assertThat(sent.advance(ImportStep.CHARGED, day(8), LATEST, null, CHARGES).step())
        .isEqualTo(ImportStep.CHARGED);
  }

  @Test
  void theDeadlinesOfTheWarehouseCountFromTheDayOfArrival() {
    assertThat(bought().freeUntil()).isNull();
    ImportJourney journey = inLaredo();
    assertThat(journey.freeUntil()).isEqualTo(LocalDate.of(2027, 1, 21));
    assertThat(journey.answerBy()).isEqualTo(LocalDate.of(2027, 2, 5));
    ImportJourney paid =
        next(
            journey.advance(ImportStep.CHARGED, day(6), LATEST, null, CHARGES), ImportStep.PAID, 6);
    assertThat(paid.freeUntil()).isNull();
  }

  @Test
  void aStepCanBeTakenBackWithWhatWasEnteredForIt() {
    ImportJourney charged = inLaredo().advance(ImportStep.CHARGED, day(6), LATEST, null, CHARGES);
    ImportJourney back = charged.undo();
    assertThat(back.step()).isEqualTo(ImportStep.IN_LAREDO);
    assertThat(back.paid().toEstafeta()).isNull();
    assertThat(back.paid().price()).isEqualByComparingTo("49.95");
    assertThatThrownBy(() -> bought().undo()).isInstanceOf(RuleViolationException.class);
  }

  @Test
  void isOnlyRegisteredWithACompleteCost() {
    ImportCosts withoutTax =
        new ImportCosts(usd("49.95"), usd("14.95"), null, null, null, null, null);
    ImportJourney journey =
        ImportJourney.start(
            null, "Planet Z", null, null, QUOTE, withoutTax, FIRST, LATEST, Instant.EPOCH);
    journey = next(next(journey, ImportStep.SHIPPED, 1), ImportStep.IN_LAREDO, 5);
    journey = journey.advance(ImportStep.CHARGED, day(6), LATEST, null, CHARGES);
    journey = next(next(journey, ImportStep.PAID, 6), ImportStep.IN_MEXICO, 7);
    ImportJourney here = next(journey, ImportStep.DELIVERED, 9);
    assertThatThrownBy(() -> here.registered(UUID.randomUUID(), day(9), LATEST))
        .isInstanceOf(RuleViolationException.class);

    ImportCosts known =
        new ImportCosts(
            usd("49.95"), usd("14.95"), usd("0"), usd("13"), usd("0"), usd("2.08"), null);
    ImportJourney corrected = here.edit("Planet Z", null, null, known, here.numbers());
    assertThat(corrected.registered(UUID.randomUUID(), day(9), LATEST).paid().total())
        .isEqualByComparingTo("79.98");
  }

  @Test
  void aCancelledOneStandsStillUntilItIsOpenedAgain() {
    ImportJourney cancelled = inLaredo().cancel(day(8), LATEST, "Refunded");
    assertThat(cancelled.open()).isFalse();
    assertThat(cancelled.answerBy()).isNull();
    assertThatThrownBy(() -> next(cancelled, ImportStep.CHARGED, 9))
        .isInstanceOf(ConflictException.class);
    assertThat(cancelled.reopen().step()).isEqualTo(ImportStep.IN_LAREDO);
  }

  private static ImportJourney bought() {
    return ImportJourney.start(
        null, "Planet Z", "12-3", null, QUOTE, EBAY, FIRST, LATEST, Instant.EPOCH);
  }

  private static ImportJourney inLaredo() {
    return next(next(bought(), ImportStep.SHIPPED, 1), ImportStep.IN_LAREDO, 5);
  }

  private static ImportJourney next(ImportJourney journey, ImportStep step, int afterDays) {
    return journey.advance(step, day(afterDays), LATEST, null, null);
  }

  private static Numbers parcel(String carrier, String tracking) {
    return new Numbers(carrier, tracking, null, null);
  }

  private static LocalDate day(int after) {
    return FIRST.plusDays(after);
  }

  private static BigDecimal usd(String amount) {
    return new BigDecimal(amount);
  }
}
