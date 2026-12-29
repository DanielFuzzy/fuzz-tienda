package com.cymbalvault.sales.presentation;

import com.cymbalvault.sales.application.SaleService;
import com.cymbalvault.sales.application.SaleService.SaleHistory;
import com.cymbalvault.sales.domain.Sale;
import com.cymbalvault.shared.domain.Money;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import java.math.BigDecimal;
import java.time.LocalDate;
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

@RestController
@RequestMapping("/api")
@Tag(name = "Sales", description = "What cymbals were really sold for")
class SaleController {

  record CreatedResponse(UUID id) {}

  /** The version is only needed for a correction. Costs that are left out are unknown. */
  record SaleRequest(
      Long version,
      @NotNull @PastOrPresent LocalDate soldOn,
      @NotNull BigDecimal price,
      @NotNull String currency,
      BigDecimal fees,
      BigDecimal shipping,
      BigDecimal otherCosts,
      String note) {

    Sale.Details toDetails() {
      return new Sale.Details(
          soldOn, new Money(price, currency), new Sale.Costs(fees, shipping, otherCosts), note);
    }
  }

  private final SaleService sales;

  SaleController(SaleService sales) {
    this.sales = sales;
  }

  @GetMapping("/cymbals/{cymbalId}/sales")
  SaleHistory ofCymbal(@PathVariable UUID cymbalId) {
    return sales.ofCymbal(cymbalId);
  }

  @PostMapping("/cymbals/{cymbalId}/sales")
  @ResponseStatus(HttpStatus.CREATED)
  CreatedResponse record(@PathVariable UUID cymbalId, @Valid @RequestBody SaleRequest request) {
    return new CreatedResponse(sales.record(cymbalId, request.toDetails()));
  }

  @PutMapping("/sales/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void correct(@PathVariable UUID id, @Valid @RequestBody SaleRequest request) {
    sales.correct(id, request.version() == null ? -1 : request.version(), request.toDetails());
  }

  @DeleteMapping("/sales/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void remove(@PathVariable UUID id, @RequestParam long version) {
    sales.remove(id, version);
  }
}
