package com.cymbalvault.currency.presentation;

import com.cymbalvault.currency.application.CurrencyService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/currencies")
@Tag(name = "Currencies", description = "Known currencies and the reporting currency")
class CurrencyController {

  /** The reporting currency is null until one is chosen. */
  record CurrenciesResponse(String reporting, List<String> known) {}

  record ReportingRequest(@NotNull String currency) {}

  private final CurrencyService currencies;

  CurrencyController(CurrencyService currencies) {
    this.currencies = currencies;
  }

  @GetMapping
  CurrenciesResponse currencies() {
    return new CurrenciesResponse(currencies.current().orElse(null), currencies.known());
  }

  @PutMapping("/reporting")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void chooseReportingCurrency(@Valid @RequestBody ReportingRequest request) {
    currencies.chooseReportingCurrency(request.currency());
  }
}
