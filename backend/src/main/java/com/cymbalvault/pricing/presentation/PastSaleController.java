package com.cymbalvault.pricing.presentation;

import com.cymbalvault.collection.api.CatalogEntries.ModelDescription;
import com.cymbalvault.pricing.application.PastSaleService;
import com.cymbalvault.pricing.application.PastSaleService.NewPastSale;
import com.cymbalvault.pricing.application.PastSaleService.PastSaleView;
import com.cymbalvault.pricing.domain.Market;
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
@RequestMapping("/api/past-sales")
@Tag(name = "Past sales", description = "Sales from before the vault, which support prices")
class PastSaleController {

  record CreatedResponse(UUID id) {}

  record PastSaleRequest(
      @NotNull String manufacturer,
      @NotNull String productLine,
      @NotNull String modelName,
      @NotNull String type,
      @NotNull BigDecimal diameterInches,
      @NotNull String title,
      @NotNull String sourceRow,
      @NotNull Market market,
      @NotNull @PastOrPresent LocalDate soldOn,
      @NotNull BigDecimal price,
      String grade,
      LocalDate boughtOn,
      BigDecimal paid) {}

  private final PastSaleService sales;

  PastSaleController(PastSaleService sales) {
    this.sales = sales;
  }

  @GetMapping
  List<PastSaleView> all() {
    return sales.all();
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  CreatedResponse add(@Valid @RequestBody PastSaleRequest request) {
    return new CreatedResponse(
        sales.add(
            new ModelDescription(
                request.manufacturer(),
                request.productLine(),
                request.modelName(),
                request.type(),
                request.diameterInches(),
                null),
            new NewPastSale(
                request.title(),
                request.sourceRow(),
                request.market(),
                request.soldOn(),
                request.price(),
                request.grade(),
                request.boughtOn(),
                request.paid())));
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void remove(@PathVariable UUID id) {
    sales.remove(id);
  }
}
