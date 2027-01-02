package com.cymbalvault.pricing.presentation;

import com.cymbalvault.aiingestion.api.CymbalNotes;
import com.cymbalvault.aiingestion.api.CymbalNotes.Described;
import com.cymbalvault.pricing.application.DraftPriceService;
import com.cymbalvault.pricing.application.DraftPriceService.DraftPriceView;
import com.cymbalvault.pricing.domain.ModelIdentity;
import com.cymbalvault.pricing.domain.PriceDraft;
import com.cymbalvault.pricing.domain.PriceDraft.Paid;
import com.cymbalvault.pricing.domain.Profit;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/draft-prices/{draftId}")
@Tag(name = "Prices of drafts", description = "The selling price has to be approved to register")
class DraftPriceController {

  record PaidRequest(
      LocalDate acquiredOn,
      @NotNull String currency,
      @NotNull @PositiveOrZero BigDecimal price,
      @PositiveOrZero BigDecimal shipping,
      @PositiveOrZero BigDecimal feesAndTaxes) {}

  /** The grade is missing while nobody has assessed it, and so are the defects. */
  record CymbalRequest(
      @NotNull String manufacturer,
      @NotNull String productLine,
      @NotNull String modelName,
      @NotNull String type,
      @NotNull BigDecimal diameterInches,
      String grade,
      @PositiveOrZero @Max(1000) Integer defects,
      @Valid PaidRequest paid) {

    PriceDraft toDraft(UUID id) {
      return new PriceDraft(
          id,
          new ModelIdentity(manufacturer, productLine, modelName, type, diameterInches),
          grade,
          defects == null ? 0 : defects,
          paid == null
              ? null
              : new Paid(
                  paid.acquiredOn(),
                  paid.currency(),
                  paid.price(),
                  paid.shipping(),
                  paid.feesAndTaxes()));
    }
  }

  /** The cymbal as the owner sees it at that moment. Without a price the suggestion is rejected. */
  record DecisionRequest(@NotNull @Valid CymbalRequest cymbal, BigDecimal price) {}

  /** The profit is null while the cost is unknown. */
  record ProfitResponse(Profit profit) {}

  record CymbalResponse(
      String manufacturer,
      String productLine,
      String modelName,
      String type,
      BigDecimal diameterInches,
      String grade,
      int defects) {}

  /**
   * The cymbal and the price are null while nobody has described it.
   *
   * @param notes whether a note can be understood
   * @param speech whether it can be spoken
   */
  record KnownResponse(CymbalResponse cymbal, DraftPriceView price, boolean notes, boolean speech) {

    static KnownResponse of(PriceDraft draft, DraftPriceView price, CymbalNotes notes) {
      ModelIdentity model = draft.model();
      return new KnownResponse(
          new CymbalResponse(
              model.manufacturer(),
              model.productLine(),
              model.name(),
              model.type(),
              model.diameterInches(),
              draft.grade(),
              draft.defects()),
          price,
          notes.available(),
          notes.listens());
    }
  }

  /** What is known so far, where null is unknown. */
  record NoteRequest(
      @Size(max = 120) String manufacturer,
      @Size(max = 120) String productLine,
      @Size(max = 120) String modelName,
      @Size(max = 20) String type,
      @Positive @Max(80) BigDecimal diameterInches,
      @Size(max = 20) String grade,
      @PositiveOrZero @Max(1000) Integer defects,
      @NotBlank @Size(max = 4000) String note) {}

  private final DraftPriceService prices;
  private final CymbalNotes notes;

  DraftPriceController(DraftPriceService prices, CymbalNotes notes) {
    this.prices = prices;
    this.notes = notes;
  }

  /** Starts nothing, unlike describing it. */
  @GetMapping
  KnownResponse known(@PathVariable UUID draftId) {
    return prices
        .known(draftId)
        .map(each -> KnownResponse.of(each.draft(), each.price(), notes))
        .orElse(new KnownResponse(null, null, notes.available(), notes.listens()));
  }

  /** What the cymbal is after the owner's note. Nothing is kept or searched for yet. */
  @PostMapping("/notes")
  Described note(@PathVariable UUID draftId, @Valid @RequestBody NoteRequest request) {
    return notes.correct(
        new Described(
            request.manufacturer(),
            request.productLine(),
            request.modelName(),
            request.type(),
            request.diameterInches(),
            request.grade(),
            request.defects() == null ? 0 : request.defects()),
        request.note());
  }

  /** Can start a search that costs money, but only one for each model and month. */
  @PutMapping
  DraftPriceView describe(@PathVariable UUID draftId, @Valid @RequestBody CymbalRequest request) {
    prices.describe(request.toDraft(draftId));
    return prices.view(draftId);
  }

  @PostMapping("/decision")
  DraftPriceView decide(@PathVariable UUID draftId, @Valid @RequestBody DecisionRequest request) {
    prices.describe(request.cymbal().toDraft(draftId));
    prices.decide(draftId, request.price());
    return prices.view(draftId);
  }

  /** Because the owner asks for it, also when the last search was not long ago. */
  @PostMapping("/searches")
  @ResponseStatus(HttpStatus.ACCEPTED)
  void search(@PathVariable UUID draftId) {
    prices.search(draftId);
  }

  @GetMapping("/profit")
  ProfitResponse tryOut(@PathVariable UUID draftId, @RequestParam BigDecimal price) {
    return new ProfitResponse(prices.tryOut(draftId, price).orElse(null));
  }
}
