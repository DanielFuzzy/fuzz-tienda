package com.cymbalvault.pricing.presentation;

import com.cymbalvault.pricing.application.SuggestionService;
import com.cymbalvault.pricing.application.SuggestionService.MarketSuggestions;
import com.cymbalvault.pricing.application.SuggestionService.WaitingView;
import com.cymbalvault.pricing.domain.Market;
import com.cymbalvault.pricing.domain.PriceDecision;
import com.cymbalvault.pricing.domain.PriceKind;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@Tag(name = "Price suggestions", description = "Suggested by rules, decided by the owner")
class SuggestionController {

  record CreatedResponse(UUID id) {}

  record PriceRequest(
      @NotNull Market market,
      @NotNull PriceKind kind,
      @NotNull String title,
      String url,
      @NotNull BigDecimal price,
      String grade,
      @NotNull @PastOrPresent LocalDate seenOn) {}

  record DecisionRequest(@NotNull PriceDecision.Kind kind, BigDecimal price) {}

  private final SuggestionService suggestions;

  SuggestionController(SuggestionService suggestions) {
    this.suggestions = suggestions;
  }

  @GetMapping("/cymbals/{cymbalId}/price-suggestions")
  List<MarketSuggestions> ofCymbal(@PathVariable UUID cymbalId) {
    return suggestions.ofCymbal(cymbalId);
  }

  @PostMapping("/cymbals/{cymbalId}/price-suggestions/{market}")
  @ResponseStatus(HttpStatus.CREATED)
  CreatedResponse suggest(@PathVariable UUID cymbalId, @PathVariable Market market) {
    return new CreatedResponse(suggestions.suggest(cymbalId, market));
  }

  @PostMapping("/cymbals/{cymbalId}/market-searches")
  @ResponseStatus(HttpStatus.ACCEPTED)
  void searchMarket(@PathVariable UUID cymbalId) {
    suggestions.searchMarket(cymbalId);
  }

  @GetMapping("/price-suggestions/waiting")
  List<WaitingView> waiting() {
    return suggestions.waiting();
  }

  @PostMapping("/price-suggestions/{id}/decision")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void decide(@PathVariable UUID id, @Valid @RequestBody DecisionRequest request) {
    suggestions.decide(id, request.kind(), request.price());
  }

  @PostMapping("/cymbals/{cymbalId}/market-prices")
  @ResponseStatus(HttpStatus.CREATED)
  CreatedResponse enter(@PathVariable UUID cymbalId, @Valid @RequestBody PriceRequest request) {
    return new CreatedResponse(
        suggestions.enter(
            cymbalId,
            request.market(),
            request.kind(),
            request.title(),
            request.url(),
            request.price(),
            request.grade(),
            request.seenOn()));
  }

  @DeleteMapping("/market-prices/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void removePrice(@PathVariable UUID id) {
    suggestions.removePrice(id);
  }
}
