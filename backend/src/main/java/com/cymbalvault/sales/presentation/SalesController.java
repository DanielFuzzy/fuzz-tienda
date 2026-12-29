package com.cymbalvault.sales.presentation;

import com.cymbalvault.sales.application.ExportService;
import com.cymbalvault.sales.application.ListingViews.ListingDetail;
import com.cymbalvault.sales.application.ListingViews.ListingView;
import com.cymbalvault.sales.application.MarketplaceListingProvider;
import com.cymbalvault.sales.application.SalesService;
import com.cymbalvault.sales.domain.ExportField;
import com.cymbalvault.sales.domain.ExportTemplate;
import com.cymbalvault.sales.domain.ListingContent;
import com.cymbalvault.sales.domain.ListingStatus;
import com.cymbalvault.sales.domain.SaleCondition;
import com.cymbalvault.sales.domain.SellingSetup;
import com.cymbalvault.shared.domain.Money;
import com.cymbalvault.shared.domain.RuleViolationException;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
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
@Tag(name = "Sales", description = "Listings, and files for the program that publishes them")
class SalesController {

  private static final int LARGEST_TEMPLATE = 1_000_000;

  record CreatedResponse(UUID id) {}

  record VersionRequest(@NotNull Long version) {}

  record ContentRequest(
      @NotNull Long version,
      @NotBlank String title,
      String description,
      @PositiveOrZero BigDecimal price,
      String currency,
      String category,
      SaleCondition condition,
      String location,
      @NotNull List<@NotNull UUID> photos) {
    ListingContent toContent() {
      return new ListingContent(
          title,
          description,
          price == null ? null : new Money(price, currency == null ? "" : currency),
          category,
          condition,
          location,
          photos);
    }
  }

  record PriceRequest(@NotNull Long version, @NotNull BigDecimal price, @NotNull String currency) {}

  record ReportRequest(
      @NotNull Long version, @NotNull ListingStatus status, String url, String note) {}

  record ExportRequest(@NotEmpty @Size(max = 10) List<@NotNull UUID> listings) {}

  record ColumnBody(@NotNull @Size(max = 200) String name, ExportField field) {}

  record TemplateBody(
      @NotEmpty List<@NotNull @Valid ColumnBody> columns,
      @NotNull @Size(min = 1, max = 1) String separator) {
    static TemplateBody of(ExportTemplate template) {
      return template == null
          ? null
          : new TemplateBody(
              template.columns().stream()
                  .map(each -> new ColumnBody(each.name(), each.field()))
                  .toList(),
              String.valueOf(template.separator()));
    }

    ExportTemplate toTemplate() {
      return new ExportTemplate(
          columns.stream()
              .map(each -> new ExportTemplate.Column(each.name(), each.field()))
              .toList(),
          separator.charAt(0));
    }
  }

  record SetupBody(
      String location,
      String category,
      Integer marginPercent,
      String photoFolder,
      @Valid TemplateBody template) {}

  private final SalesService sales;
  private final ExportService exports;

  SalesController(SalesService sales, ExportService exports) {
    this.sales = sales;
    this.exports = exports;
  }

  @GetMapping("/listings")
  List<ListingView> all() {
    return sales.all();
  }

  @GetMapping("/listings/{id}")
  ListingDetail detail(@PathVariable UUID id) {
    return sales.detail(id);
  }

  /** Writes a draft from what is known about the cymbal, in the language of the interface. */
  @PostMapping("/cymbals/{cymbalId}/listings")
  @ResponseStatus(HttpStatus.CREATED)
  CreatedResponse start(@PathVariable UUID cymbalId, Locale locale) {
    return new CreatedResponse(sales.start(cymbalId, locale));
  }

  @PutMapping("/listings/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void edit(@PathVariable UUID id, @Valid @RequestBody ContentRequest request) {
    sales.edit(id, request.version(), request.toContent());
  }

  @PostMapping("/listings/{id}/approval")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void approve(@PathVariable UUID id, @Valid @RequestBody VersionRequest request) {
    sales.approve(id, request.version());
  }

  /**
   * Brings the line about the delivery up to date. A published listing keeps its state, because the
   * owner has already changed the text on the marketplace.
   */
  @PostMapping("/listings/{id}/delivery-note")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void renewDeliveryNote(
      @PathVariable UUID id, @Valid @RequestBody VersionRequest request, Locale locale) {
    sales.renewDeliveryNote(id, request.version(), locale);
  }

  /** The owner has changed the price of a published listing on the marketplace. */
  @PutMapping("/listings/{id}/price")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void reprice(@PathVariable UUID id, @Valid @RequestBody PriceRequest request) {
    sales.reprice(id, request.version(), new Money(request.price(), request.currency()));
  }

  /** The owner tells what happened on the marketplace. The vault can't see it. */
  @PostMapping("/listings/{id}/status")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void report(@PathVariable UUID id, @Valid @RequestBody ReportRequest request) {
    sales.report(id, request.version(), request.status(), request.url(), request.note());
  }

  @PostMapping("/listings/export")
  void export(@Valid @RequestBody ExportRequest request, HttpServletResponse response)
      throws IOException {
    MarketplaceListingProvider.Package made = exports.export(request.listings());
    try {
      response.setContentType("application/zip");
      response.setHeader("Content-Disposition", "attachment; filename=\"" + made.name() + "\"");
      response.setContentLengthLong(Files.size(made.file()));
      Files.copy(made.file(), response.getOutputStream());
    } finally {
      Files.deleteIfExists(made.file());
    }
  }

  @GetMapping("/sales/setup")
  SetupBody setup() {
    SellingSetup setup = exports.setup();
    return new SetupBody(
        setup.location(),
        setup.category(),
        setup.marginPercent(),
        setup.photoFolder(),
        TemplateBody.of(setup.template()));
  }

  @PutMapping("/sales/setup")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void saveSetup(@Valid @RequestBody SetupBody request) {
    exports.saveSetup(
        new SellingSetup(
            request.location(),
            request.category(),
            request.marginPercent(),
            request.photoFolder(),
            request.template() == null ? null : request.template().toTemplate()));
  }

  /** The body is ZapLister's empty CSV template. The answer is a suggestion; nothing is saved. */
  @PostMapping("/sales/setup/template")
  TemplateBody readTemplate(InputStream body) throws IOException {
    byte[] file = body.readNBytes(LARGEST_TEMPLATE + 1);
    if (file.length > LARGEST_TEMPLATE) {
      throw new RuleViolationException("media_too_large", "The file can be at most 1 MB");
    }
    return TemplateBody.of(exports.readTemplate(file));
  }
}
