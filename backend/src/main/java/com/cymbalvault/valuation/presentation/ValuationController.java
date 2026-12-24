package com.cymbalvault.valuation.presentation;

import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.valuation.application.MarketEstimator;
import com.cymbalvault.valuation.application.MarketEstimator.Estimate;
import com.cymbalvault.valuation.application.ValuationQueries;
import com.cymbalvault.valuation.application.ValuationService;
import com.cymbalvault.valuation.application.ValuationViews.ValuationSummary;
import com.cymbalvault.valuation.application.ValuationViews.ValuationView;
import com.cymbalvault.valuation.domain.Confidence;
import com.cymbalvault.valuation.domain.MarketListing;
import com.cymbalvault.valuation.domain.Valuation;
import com.cymbalvault.valuation.domain.ValuationMethod;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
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
@Tag(name = "Valuations", description = "Estimates of what cymbals are worth, never sale prices")
class ValuationController {

  record CreatedResponse(UUID id) {}

  record ListingRequest(
      @NotBlank @Size(max = 300) String title,
      @Size(max = 2000) String url,
      @NotNull MarketListing.Kind kind,
      @NotNull @PositiveOrZero BigDecimal price,
      @NotNull String currency,
      @NotNull @PastOrPresent LocalDate seenOn) {
    MarketListing toListing() {
      return new MarketListing(title, url, kind, new Money(price, currency), seenOn);
    }
  }

  record ValuationRequest(
      @NotNull @PositiveOrZero BigDecimal amount,
      @NotNull String currency,
      @NotNull @PastOrPresent LocalDate valuedOn,
      @NotNull ValuationMethod method,
      @NotNull Confidence confidence,
      @Size(max = Valuation.MAX_LISTINGS) List<@NotNull @Valid ListingRequest> listings,
      @Size(max = 2000) String notes) {
    Valuation.Details toDetails() {
      return new Valuation.Details(
          new Money(amount, currency),
          valuedOn,
          method,
          confidence,
          listings == null ? List.of() : listings.stream().map(ListingRequest::toListing).toList(),
          notes);
    }
  }

  record EstimateRequest(
      @NotNull String currency,
      @NotEmpty @Size(max = Valuation.MAX_LISTINGS)
          List<@NotNull @Valid ListingRequest> listings) {}

  private final ValuationService valuations;
  private final ValuationQueries queries;
  private final MarketEstimator estimator;

  ValuationController(
      ValuationService valuations, ValuationQueries queries, MarketEstimator estimator) {
    this.valuations = valuations;
    this.queries = queries;
    this.estimator = estimator;
  }

  @GetMapping("/valuations/summary")
  ValuationSummary summary() {
    return queries.summary();
  }

  @GetMapping("/cymbals/{cymbalId}/valuations")
  List<ValuationView> ofCymbal(@PathVariable UUID cymbalId) {
    return queries.ofCymbal(cymbalId);
  }

  @PostMapping("/cymbals/{cymbalId}/valuations")
  @ResponseStatus(HttpStatus.CREATED)
  CreatedResponse record(
      @PathVariable UUID cymbalId, @Valid @RequestBody ValuationRequest request) {
    return new CreatedResponse(valuations.record(cymbalId, request.toDetails()));
  }

  @DeleteMapping("/valuations/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void remove(@PathVariable UUID id) {
    valuations.remove(id);
  }

  @PostMapping("/valuations/{id}/conversion/retry")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void convertAgain(@PathVariable UUID id) {
    valuations.convertAgain(id);
  }

  /** Suggests an amount from comparable listings. Nothing is saved. */
  @PostMapping("/valuations/estimate")
  Estimate estimate(@Valid @RequestBody EstimateRequest request) {
    Money.currency(request.currency());
    return estimator
        .estimate(
            request.currency(), request.listings().stream().map(ListingRequest::toListing).toList())
        .orElseThrow(() ->
            new RuleViolationException(
                "listings_not_convertible",
                "None of the prices could be converted into " + request.currency()));
  }
}
