package com.cymbalvault.pricing.presentation;

import com.cymbalvault.pricing.application.PricingService;
import com.cymbalvault.pricing.application.PricingService.Prospect;
import com.cymbalvault.pricing.application.PricingViews.PricingView;
import com.cymbalvault.pricing.domain.Market;
import com.cymbalvault.pricing.domain.MarketRules;
import com.cymbalvault.pricing.domain.Profit;
import com.cymbalvault.shared.domain.Money;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@Tag(name = "Pricing", description = "Costs, profit, margin and markup, for each market by itself")
class PricingController {

  record CreatedResponse(UUID id) {}

  record ExpenseRequest(
      @NotNull @PastOrPresent LocalDate spentOn,
      @NotNull String purpose,
      @NotNull BigDecimal amount,
      @NotNull String currency) {}

  record RulesRequest(
      BigDecimal feePercent,
      BigDecimal shipping,
      BigDecimal otherCosts,
      BigDecimal minimumProfit,
      BigDecimal minimumMarginPercent,
      BigDecimal usedPercent) {}

  private final PricingService pricing;

  PricingController(PricingService pricing) {
    this.pricing = pricing;
  }

  @GetMapping("/cymbals/{cymbalId}/pricing")
  PricingView ofCymbal(@PathVariable UUID cymbalId) {
    return pricing.ofCymbal(cymbalId);
  }

  @GetMapping("/cymbals/{cymbalId}/pricing/{market}/profit")
  Profit tryOut(
      @PathVariable UUID cymbalId, @PathVariable Market market, @RequestParam BigDecimal price) {
    return pricing.tryOut(cymbalId, market, price);
  }

  @PostMapping("/cymbals/{cymbalId}/expenses")
  @ResponseStatus(HttpStatus.CREATED)
  CreatedResponse spend(@PathVariable UUID cymbalId, @Valid @RequestBody ExpenseRequest request) {
    return new CreatedResponse(
        pricing.spend(
            cymbalId,
            request.spentOn(),
            request.purpose(),
            new Money(request.amount(), request.currency())));
  }

  @DeleteMapping("/expenses/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void removeExpense(@PathVariable UUID id) {
    pricing.removeExpense(id);
  }

  @GetMapping("/pricing/markets")
  List<MarketRules> rules() {
    return pricing.rules();
  }

  /** For something that isn't bought yet, so the cost comes from the one who asks. */
  @GetMapping("/pricing/markets/{market}/profit")
  Prospect prospect(
      @PathVariable Market market,
      @RequestParam BigDecimal cost,
      @RequestParam @Size(min = 1, max = 10) List<BigDecimal> price) {
    return pricing.prospect(market, cost, price);
  }

  @PutMapping("/pricing/markets/{market}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void save(@PathVariable Market market, @RequestBody RulesRequest request) {
    pricing.save(
        new MarketRules(
            market,
            request.feePercent(),
            request.shipping(),
            request.otherCosts(),
            request.minimumProfit(),
            request.minimumMarginPercent(),
            request.usedPercent()));
  }
}
