package com.cymbalvault.imports.application;

import com.cymbalvault.collection.api.CymbalDirectory.CymbalReference;
import com.cymbalvault.imports.domain.ImportCosts;
import com.cymbalvault.imports.domain.ImportJourney;
import com.cymbalvault.imports.domain.ImportJourney.Cancellation;
import com.cymbalvault.imports.domain.ImportJourney.Numbers;
import com.cymbalvault.imports.domain.ImportJourney.Receipt;
import com.cymbalvault.imports.domain.ImportJourney.WaitingFor;
import com.cymbalvault.imports.domain.ImportStep;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** What the owner sees of an import. Amounts are in US dollars. */
public final class ImportViews {

  private ImportViews() {}

  /** Null for everything that is not known. */
  public record CostsView(
      BigDecimal price,
      BigDecimal shipping,
      BigDecimal salesTax,
      BigDecimal fee,
      BigDecimal importTax,
      BigDecimal iva,
      BigDecimal other,
      BigDecimal toEbay,
      BigDecimal toEstafeta,
      BigDecimal total,
      boolean complete) {

    static CostsView of(ImportCosts costs) {
      return new CostsView(
          costs.price(),
          costs.shipping(),
          costs.salesTax(),
          costs.fee(),
          costs.importTax(),
          costs.iva(),
          costs.other(),
          costs.toEbay(),
          costs.toEstafeta(),
          costs.total(),
          costs.complete());
    }
  }

  public record StepView(ImportStep step, LocalDate on) {}

  /**
   * @param next null when nothing more can happen
   * @param freeUntil the last day that Estafeta stores it without costs, while it does
   * @param answerBy the last day before it counts as abandoned, while it is stored
   * @param cymbal null until it is registered
   */
  public record ImportView(
      UUID id,
      UUID offerId,
      String name,
      String orderNumber,
      String note,
      ImportStep step,
      ImportStep next,
      WaitingFor waitingFor,
      boolean open,
      List<StepView> steps,
      CostsView expected,
      CostsView paid,
      Numbers numbers,
      Receipt receipt,
      LocalDate freeUntil,
      LocalDate answerBy,
      CymbalReference cymbal,
      Cancellation cancellation,
      long version) {

    static ImportView of(ImportJourney journey, CymbalReference cymbal) {
      return new ImportView(
          journey.id(),
          journey.offerId(),
          journey.name(),
          journey.orderNumber(),
          journey.note(),
          journey.step(),
          journey.open() ? journey.step().next() : null,
          journey.waitingFor(),
          journey.open(),
          journey.days().entrySet().stream()
              .map(each -> new StepView(each.getKey(), each.getValue()))
              .toList(),
          CostsView.of(journey.expected()),
          CostsView.of(journey.paid()),
          journey.numbers(),
          journey.receipt(),
          journey.freeUntil(),
          journey.answerBy(),
          cymbal,
          journey.cancellation(),
          journey.version());
    }
  }
}
