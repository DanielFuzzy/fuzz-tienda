package com.cymbalvault.pricing.presentation;

import com.cymbalvault.pricing.application.OwnPriceService;
import com.cymbalvault.pricing.application.OwnPriceService.Similar;
import com.cymbalvault.pricing.domain.Likeness.Known;
import com.cymbalvault.pricing.domain.OwnPrice;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/own-prices")
@Tag(name = "Own prices", description = "What the owner says that finds would sell for")
class OwnPriceController {

  /** The cymbal as far as it is known. */
  record CymbalRequest(
      @Size(max = 120) String manufacturer,
      @Size(max = 120) String productLine,
      @Size(max = 120) String modelName,
      @Size(max = 20) String type,
      @Positive @Max(80) BigDecimal diameterInches) {

    Known known() {
      return new Known(manufacturer, productLine, modelName, type, diameterInches);
    }
  }

  record OwnPriceRequest(@NotNull BigDecimal price, @NotNull @Valid CymbalRequest cymbal) {}

  record OwnPriceResponse(UUID id, BigDecimal price, String currency, Instant setAt) {

    static OwnPriceResponse of(OwnPrice own) {
      return new OwnPriceResponse(own.id(), own.price(), own.market().currency(), own.setAt());
    }
  }

  private final OwnPriceService prices;

  OwnPriceController(OwnPriceService prices) {
    this.prices = prices;
  }

  @GetMapping
  List<OwnPriceResponse> all() {
    return prices.all().stream().map(OwnPriceResponse::of).toList();
  }

  @PutMapping("/{id}")
  OwnPriceResponse set(@PathVariable UUID id, @Valid @RequestBody OwnPriceRequest request) {
    return OwnPriceResponse.of(prices.set(id, request.price(), request.cymbal().known()));
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void remove(@PathVariable UUID id) {
    prices.remove(id);
  }

  /** What the owner sold or priced before that is like this find, the closest first. */
  @GetMapping("/{id}/similar")
  List<Similar> similar(@PathVariable UUID id, @Valid CymbalRequest cymbal) {
    return prices.similar(id, cymbal.known());
  }
}
