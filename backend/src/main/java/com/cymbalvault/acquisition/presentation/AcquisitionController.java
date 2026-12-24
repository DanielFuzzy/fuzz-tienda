package com.cymbalvault.acquisition.presentation;

import com.cymbalvault.acquisition.application.AcquisitionQueries;
import com.cymbalvault.acquisition.application.AcquisitionService;
import com.cymbalvault.acquisition.application.AcquisitionViews.AcquisitionSummary;
import com.cymbalvault.acquisition.application.AcquisitionViews.AcquisitionView;
import com.cymbalvault.acquisition.application.ListingReader;
import com.cymbalvault.acquisition.application.ListingReader.Listing;
import com.cymbalvault.acquisition.domain.AcquisitionDetails;
import com.cymbalvault.acquisition.domain.AcquisitionSource;
import com.cymbalvault.acquisition.domain.Cost;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@Tag(
    name = "Acquisitions",
    description = "How cymbals came into the collection, and what they cost")
class AcquisitionController {

  record CreatedResponse(UUID id) {}

  /** Leave out what is not known. Zero means that something was free. */
  record DetailsRequest(
      @NotNull AcquisitionSource source,
      @Size(max = 200) String sourceName,
      @PastOrPresent LocalDate acquiredOn,
      String currency,
      @PositiveOrZero BigDecimal price,
      @PositiveOrZero BigDecimal shipping,
      @PositiveOrZero BigDecimal feesAndTaxes,
      @Size(max = 300) String seller,
      @Size(max = 2000) String listingUrl,
      @Size(max = 1000) String advertisedCondition,
      @Size(max = 2000) String notes) {
    AcquisitionDetails toDetails() {
      return new AcquisitionDetails(
          source,
          sourceName,
          acquiredOn,
          new Cost(currency, price, shipping, feesAndTaxes),
          seller,
          listingUrl,
          advertisedCondition,
          notes);
    }
  }

  record CorrectionRequest(@NotNull Long version, @NotNull @Valid DetailsRequest details) {}

  /** One unit of the original currency is worth this many units of the target. */
  record RateRequest(@NotNull String target, @NotNull BigDecimal rate) {}

  record ListingRequest(@NotBlank @Size(max = 2000) String url) {}

  private final AcquisitionService acquisitions;
  private final AcquisitionQueries queries;
  private final ListingReader listings;

  AcquisitionController(
      AcquisitionService acquisitions, AcquisitionQueries queries, ListingReader listings) {
    this.acquisitions = acquisitions;
    this.queries = queries;
    this.listings = listings;
  }

  @GetMapping("/acquisitions")
  List<AcquisitionView> all() {
    return queries.all();
  }

  @GetMapping("/acquisitions/summary")
  AcquisitionSummary summary() {
    return queries.summary();
  }

  @GetMapping("/cymbals/{cymbalId}/acquisitions")
  List<AcquisitionView> ofCymbal(@PathVariable UUID cymbalId) {
    return queries.ofCymbal(cymbalId);
  }

  @PostMapping("/cymbals/{cymbalId}/acquisitions")
  @ResponseStatus(HttpStatus.CREATED)
  CreatedResponse record(@PathVariable UUID cymbalId, @Valid @RequestBody DetailsRequest request) {
    return new CreatedResponse(acquisitions.record(cymbalId, request.toDetails()));
  }

  @PutMapping("/acquisitions/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void correct(@PathVariable UUID id, @Valid @RequestBody CorrectionRequest request) {
    acquisitions.correct(id, request.version(), request.details().toDetails());
  }

  @DeleteMapping("/acquisitions/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void remove(@PathVariable UUID id) {
    acquisitions.remove(id);
  }

  @PutMapping("/acquisitions/{id}/conversion")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void convertByHand(@PathVariable UUID id, @Valid @RequestBody RateRequest request) {
    acquisitions.convertByHand(id, request.target(), request.rate());
  }

  @PostMapping("/acquisitions/{id}/conversion/retry")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void convertAgain(@PathVariable UUID id) {
    acquisitions.convertAgain(id);
  }

  /** Reads a public product page and suggests values. Nothing is saved. */
  @PostMapping("/listings/preview")
  Listing previewListing(@Valid @RequestBody ListingRequest request) {
    return listings.read(request.url());
  }
}
