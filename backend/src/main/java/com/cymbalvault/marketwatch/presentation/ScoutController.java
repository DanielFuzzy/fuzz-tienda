package com.cymbalvault.marketwatch.presentation;

import com.cymbalvault.marketwatch.application.DiscoveryProvider.ConnectionTest;
import com.cymbalvault.marketwatch.application.DiscoveryProvider.CriterionSupport;
import com.cymbalvault.marketwatch.application.ScoutInbox;
import com.cymbalvault.marketwatch.application.ScoutInbox.CorrectionCommand;
import com.cymbalvault.marketwatch.application.ScoutInbox.DescribedCymbal;
import com.cymbalvault.marketwatch.application.ScoutInbox.Shelf;
import com.cymbalvault.marketwatch.application.ScoutInbox.VerdictCommand;
import com.cymbalvault.marketwatch.application.ScoutService;
import com.cymbalvault.marketwatch.application.ScoutService.DefinitionCommand;
import com.cymbalvault.marketwatch.application.ScoutService.SubscriptionCommand;
import com.cymbalvault.marketwatch.application.ScoutViews.DefinitionView;
import com.cymbalvault.marketwatch.application.ScoutViews.ExecutionView;
import com.cymbalvault.marketwatch.application.ScoutViews.OfferDetail;
import com.cymbalvault.marketwatch.application.ScoutViews.OfferView;
import com.cymbalvault.marketwatch.application.ScoutViews.OverviewView;
import com.cymbalvault.marketwatch.application.ScoutViews.ProviderView;
import com.cymbalvault.marketwatch.application.ScoutViews.QuoteView;
import com.cymbalvault.marketwatch.application.ScoutViews.VerdictsView;
import com.cymbalvault.marketwatch.domain.BuyingFormat;
import com.cymbalvault.marketwatch.domain.CymbalReading;
import com.cymbalvault.marketwatch.domain.DecisionAction;
import com.cymbalvault.marketwatch.domain.EquipmentCategory;
import com.cymbalvault.marketwatch.domain.ItemCondition;
import com.cymbalvault.marketwatch.domain.LeftOut;
import com.cymbalvault.marketwatch.domain.Priority;
import com.cymbalvault.marketwatch.domain.Schedule;
import com.cymbalvault.marketwatch.domain.SearchCriteria;
import com.cymbalvault.marketwatch.domain.VerdictReason;
import com.cymbalvault.shared.application.PageResult;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Gear Scout, for the owner only: searches on outside marketplaces and what they found. */
@RestController
@RequestMapping("/api/marketwatch")
@Tag(name = "Gear Scout", description = "Searches for equipment to buy on outside marketplaces")
class ScoutController {

  record CreatedResponse(UUID id) {}

  record VersionRequest(@NotNull Long version) {}

  record CriteriaBody(
      @NotNull EquipmentCategory category,
      String keywords,
      String brand,
      String model,
      String size,
      ItemCondition minCondition,
      BigDecimal minPrice,
      BigDecimal maxPrice,
      String currency,
      String itemCountry,
      String shipsToCountry,
      String shipsToPostalCode,
      Set<BuyingFormat> buyingFormats,
      List<String> leftOut) {
    SearchCriteria toCriteria() {
      return new SearchCriteria(
          category,
          keywords,
          brand,
          model,
          size,
          minCondition,
          minPrice,
          maxPrice,
          currency,
          itemCountry,
          shipsToCountry,
          shipsToPostalCode,
          buyingFormats,
          new LeftOut(leftOut));
    }
  }

  record ScheduleBody(
      @NotNull Schedule.Kind kind, Integer hours, LocalTime at, @NotBlank String zone) {
    Schedule toSchedule() {
      return new Schedule(kind, hours, at, Schedule.zone(zone));
    }
  }

  record SubscriptionBody(
      @NotBlank String provider,
      String marketplace,
      Map<String, String> settings,
      @NotNull @Valid ScheduleBody schedule) {
    SubscriptionCommand toCommand() {
      return new SubscriptionCommand(provider, marketplace, settings, schedule.toSchedule());
    }
  }

  record DefinitionBody(
      @NotBlank String name,
      String notes,
      Priority priority,
      @NotNull @Valid CriteriaBody criteria) {
    DefinitionCommand toCommand() {
      return new DefinitionCommand(name, notes, priority, criteria.toCriteria());
    }
  }

  record CreateRequest(
      @NotNull @Valid DefinitionBody search,
      @Size(max = 5) List<@Valid SubscriptionBody> subscriptions) {}

  record EditRequest(@NotNull Long version, @NotNull @Valid DefinitionBody search) {}

  record ChangeSubscriptionRequest(
      @NotNull Long version,
      String marketplace,
      Map<String, String> settings,
      @NotNull @Valid ScheduleBody schedule) {}

  record DecisionRequest(@NotNull Long version, @NotNull DecisionAction action, String reason) {}

  record VerdictRequest(
      @NotNull Long version,
      @NotNull Boolean good,
      Set<VerdictReason> reasons,
      String item,
      BigDecimal most,
      String currency) {}

  record ProposalRequest(@NotNull Long version, @NotNull BigDecimal amount) {}

  record AnswerRequest(@NotNull Long version, @NotNull Boolean accepted) {}

  record NoteRequest(@NotNull Long version, String note) {}

  record CorrectionRequest(
      BigDecimal diameterInches,
      Integer grams,
      BigDecimal boxLength,
      BigDecimal boxWidth,
      BigDecimal boxHeight,
      String madeIn) {

    CorrectionCommand toCommand() {
      return new CorrectionCommand(diameterInches, grams, boxLength, boxWidth, boxHeight, madeIn);
    }
  }

  private final ScoutService scout;
  private final ScoutInbox offers;

  ScoutController(ScoutService scout, ScoutInbox offers) {
    this.scout = scout;
    this.offers = offers;
  }

  @GetMapping("/overview")
  OverviewView overview() {
    return scout.overview();
  }

  // Sources

  @GetMapping("/providers")
  List<ProviderView> providers() {
    return scout.providers();
  }

  /** Calls the provider with the keys of the server. The answer never contains a key. */
  @PostMapping("/providers/{key}/test")
  ConnectionTest test(@PathVariable String key) {
    return scout.test(key);
  }

  /** How each source would use the criteria, before they are saved. */
  @PostMapping("/translation")
  Map<String, List<CriterionSupport>> translate(@Valid @RequestBody CriteriaBody criteria) {
    return scout.translate(criteria.toCriteria());
  }

  // Searches

  @GetMapping("/search-definitions")
  List<DefinitionView> definitions(@RequestParam(defaultValue = "false") boolean archived) {
    return scout.definitions(archived);
  }

  @PostMapping("/search-definitions")
  @ResponseStatus(HttpStatus.CREATED)
  CreatedResponse create(@Valid @RequestBody CreateRequest request) {
    List<SubscriptionCommand> subscriptions =
        request.subscriptions() == null
            ? List.of()
            : request.subscriptions().stream().map(SubscriptionBody::toCommand).toList();
    return new CreatedResponse(scout.create(request.search().toCommand(), subscriptions));
  }

  @GetMapping("/search-definitions/{id}")
  DefinitionView definition(@PathVariable UUID id) {
    return scout.definition(id);
  }

  @PutMapping("/search-definitions/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void edit(@PathVariable UUID id, @Valid @RequestBody EditRequest request) {
    scout.edit(id, request.version(), request.search().toCommand());
  }

  @PostMapping("/search-definitions/{id}/copy")
  @ResponseStatus(HttpStatus.CREATED)
  CreatedResponse copy(@PathVariable UUID id) {
    return new CreatedResponse(scout.copy(id));
  }

  @PostMapping("/search-definitions/{id}/archive")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void archive(@PathVariable UUID id, @Valid @RequestBody VersionRequest request) {
    scout.archive(id, request.version());
  }

  @PostMapping("/search-definitions/{id}/restore")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void restore(@PathVariable UUID id, @Valid @RequestBody VersionRequest request) {
    scout.restore(id, request.version());
  }

  @PostMapping("/search-definitions/{id}/subscriptions")
  @ResponseStatus(HttpStatus.CREATED)
  CreatedResponse subscribe(@PathVariable UUID id, @Valid @RequestBody SubscriptionBody request) {
    return new CreatedResponse(scout.subscribe(id, request.toCommand()));
  }

  @PutMapping("/subscriptions/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void change(@PathVariable UUID id, @Valid @RequestBody ChangeSubscriptionRequest request) {
    scout.change(
        id,
        request.version(),
        request.marketplace(),
        request.settings(),
        request.schedule().toSchedule());
  }

  @PostMapping("/subscriptions/{id}/pause")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void pause(@PathVariable UUID id, @Valid @RequestBody VersionRequest request) {
    scout.pause(id, request.version());
  }

  @PostMapping("/subscriptions/{id}/resume")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void resume(@PathVariable UUID id, @Valid @RequestBody VersionRequest request) {
    scout.resume(id, request.version());
  }

  @PostMapping("/subscriptions/{id}/archive")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void unsubscribe(@PathVariable UUID id, @Valid @RequestBody VersionRequest request) {
    scout.unsubscribe(id, request.version());
  }

  @PostMapping("/subscriptions/{id}/run")
  @ResponseStatus(HttpStatus.ACCEPTED)
  CreatedResponse run(@PathVariable UUID id) {
    return new CreatedResponse(scout.run(id));
  }

  // Runs

  @GetMapping("/executions")
  PageResult<ExecutionView> executions(
      @RequestParam(required = false) UUID subscription,
      @RequestParam(required = false) UUID search,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size) {
    return scout.executions(subscription, search, Math.max(0, page), Math.clamp(size, 1, 100));
  }

  @GetMapping("/executions/{id}")
  ExecutionView execution(@PathVariable UUID id) {
    return scout.execution(id);
  }

  // Finds

  @GetMapping("/opportunities")
  PageResult<OfferView> opportunities(
      @RequestParam(required = false) Shelf shelf,
      @RequestParam(defaultValue = "false") boolean cymbals,
      @RequestParam(required = false) String provider,
      @RequestParam(required = false) UUID search,
      @RequestParam(required = false) String text,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size) {
    return offers.offers(shelf, cymbals, provider, search, text, page, size);
  }

  @GetMapping("/opportunities/{id}")
  OfferDetail opportunity(@PathVariable UUID id) {
    return offers.offer(id);
  }

  @PostMapping("/opportunities/{id}/decisions")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void decide(@PathVariable UUID id, @Valid @RequestBody DecisionRequest request) {
    offers.decide(id, request.version(), request.action(), request.reason());
  }

  @PutMapping("/opportunities/{id}/verdict")
  OfferView judge(@PathVariable UUID id, @Valid @RequestBody VerdictRequest request) {
    return offers.judge(
        id,
        request.version(),
        new VerdictCommand(
            request.good(), request.reasons(), request.item(), request.most(), request.currency()));
  }

  /** Brings back a find that was set aside. */
  @PostMapping("/opportunities/{id}/cymbal")
  OfferView confirmCymbal(@PathVariable UUID id) {
    return offers.confirmCymbal(id);
  }

  @GetMapping("/verdicts")
  VerdictsView verdicts() {
    return offers.verdicts();
  }

  @PutMapping("/opportunities/{id}/note")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void note(@PathVariable UUID id, @Valid @RequestBody NoteRequest request) {
    offers.note(id, request.version(), request.note());
  }

  /** What the owner says about the delivered cost of a cymbal. Empty fields are estimated again. */
  @PutMapping("/opportunities/{id}/quote")
  OfferView correct(@PathVariable UUID id, @RequestBody CorrectionRequest request) {
    return offers.correct(id, request.toCommand());
  }

  /** What the find would cost delivered at another price. Nothing is stored. */
  @GetMapping("/opportunities/{id}/quote")
  QuoteView quoteAt(@PathVariable UUID id, @RequestParam BigDecimal price) {
    return offers.quoteAt(id, price);
  }

  /** Notes an offer that the owner sent on the marketplace. Nothing is sent from here. */
  @PutMapping("/opportunities/{id}/proposal")
  OfferView propose(@PathVariable UUID id, @Valid @RequestBody ProposalRequest request) {
    return offers.propose(id, request.version(), request.amount());
  }

  @PostMapping("/opportunities/{id}/proposal/answer")
  OfferView answer(@PathVariable UUID id, @Valid @RequestBody AnswerRequest request) {
    return offers.answer(id, request.version(), request.accepted());
  }

  @DeleteMapping("/opportunities/{id}/proposal")
  OfferView withdraw(@PathVariable UUID id, @RequestParam long version) {
    return offers.withdraw(id, version);
  }

  /** What a cymbal described by hand costs delivered in Mexico. Nothing is stored. */
  @PostMapping("/quotes")
  QuoteView quote(@RequestBody DescribedCymbal cymbal) {
    return offers.quote(cymbal);
  }

  /** Which cymbal the listing offers. A post, because it asks the provider again. */
  @PostMapping("/opportunities/{id}/reading")
  CymbalReading read(@PathVariable UUID id) {
    return offers.read(id);
  }

  @PostMapping("/opportunities/{id}/refresh")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void refresh(@PathVariable UUID id) {
    offers.refresh(id);
  }
}
