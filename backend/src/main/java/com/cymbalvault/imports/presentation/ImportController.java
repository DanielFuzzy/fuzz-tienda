package com.cymbalvault.imports.presentation;

import com.cymbalvault.imports.application.ImportService;
import com.cymbalvault.imports.application.ImportService.NewImport;
import com.cymbalvault.imports.application.ImportViews.ImportView;
import com.cymbalvault.imports.domain.ImportCosts;
import com.cymbalvault.imports.domain.ImportCosts.Charges;
import com.cymbalvault.imports.domain.ImportJourney.Numbers;
import com.cymbalvault.imports.domain.ImportStep;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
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

/** Every change names the version it was made from, so that two tabs never overwrite each other. */
@RestController
@RequestMapping("/api/imports")
@Tag(name = "Imports", description = "What was bought on eBay, on its way through Laredo")
class ImportController {

  record Created(UUID id) {}

  record StepRequest(
      long version,
      @NotNull ImportStep step,
      @NotNull LocalDate on,
      Numbers numbers,
      Charges charges) {}

  record DayRequest(long version, @NotNull LocalDate on) {}

  record EditRequest(
      long version,
      String name,
      String orderNumber,
      String note,
      @NotNull ImportCosts paid,
      @NotNull Numbers numbers) {}

  record CancelRequest(long version, @NotNull LocalDate on, String reason) {}

  record RegisterRequest(
      long version, @NotNull UUID cymbalId, @NotNull LocalDate on, boolean onlyLink) {}

  private final ImportService imports;

  ImportController(ImportService imports) {
    this.imports = imports;
  }

  @GetMapping
  List<ImportView> all(@RequestParam(defaultValue = "false") boolean open) {
    return imports.all(open);
  }

  @GetMapping("/{id}")
  ImportView one(@PathVariable UUID id) {
    return imports.one(id);
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  Created start(@RequestBody NewImport purchase) {
    return new Created(imports.start(purchase));
  }

  @PutMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void edit(@PathVariable UUID id, @Valid @RequestBody EditRequest request) {
    imports.edit(
        id,
        request.version(),
        request.name(),
        request.orderNumber(),
        request.note(),
        request.paid(),
        request.numbers());
  }

  @PostMapping("/{id}/steps")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void advance(@PathVariable UUID id, @Valid @RequestBody StepRequest request) {
    imports.advance(
        id, request.version(), request.step(), request.on(), request.numbers(), request.charges());
  }

  @DeleteMapping("/{id}/steps/last")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void undo(@PathVariable UUID id, @RequestParam long version) {
    imports.undo(id, version);
  }

  @PutMapping("/{id}/receipt/request")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void receiptAsked(@PathVariable UUID id, @Valid @RequestBody DayRequest request) {
    imports.receiptAsked(id, request.version(), request.on());
  }

  @PutMapping("/{id}/receipt/sent")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void receiptSent(@PathVariable UUID id, @Valid @RequestBody DayRequest request) {
    imports.receiptSent(id, request.version(), request.on());
  }

  @PutMapping("/{id}/cymbal")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void register(@PathVariable UUID id, @Valid @RequestBody RegisterRequest request) {
    imports.register(id, request.version(), request.cymbalId(), request.on(), request.onlyLink());
  }

  @PutMapping("/{id}/cancellation")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void cancel(@PathVariable UUID id, @Valid @RequestBody CancelRequest request) {
    imports.cancel(id, request.version(), request.on(), request.reason());
  }

  @DeleteMapping("/{id}/cancellation")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void reopen(@PathVariable UUID id, @RequestParam long version) {
    imports.reopen(id, version);
  }
}
