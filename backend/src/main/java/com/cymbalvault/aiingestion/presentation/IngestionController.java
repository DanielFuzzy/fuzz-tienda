package com.cymbalvault.aiingestion.presentation;

import com.cymbalvault.acquisition.api.AcquisitionRecording.NewAcquisition;
import com.cymbalvault.acquisition.api.AcquisitionRecording.NewDelivery;
import com.cymbalvault.aiingestion.application.IngestionService;
import com.cymbalvault.aiingestion.application.IngestionViews.Confirmed;
import com.cymbalvault.aiingestion.application.IngestionViews.Overview;
import com.cymbalvault.aiingestion.application.IngestionViews.SessionView;
import com.cymbalvault.aiingestion.domain.OwnerLanguage;
import com.cymbalvault.collection.api.CymbalRegistration.Damage;
import com.cymbalvault.collection.api.CymbalRegistration.FirstAssessment;
import com.cymbalvault.collection.api.CymbalRegistration.NewCymbal;
import com.cymbalvault.media.api.MediaIntake.Permission;
import com.cymbalvault.media.api.MediaIntake.Purpose;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
@RequestMapping("/api/ingestions")
@Tag(name = "Ingestion", description = "Registering a cymbal from photos and evidence")
class IngestionController {

  record StartedResponse(UUID id) {}

  record FileRequest(
      @NotNull Purpose kind,
      @NotBlank @Size(max = 255) String fileName,
      @NotNull @Size(max = 100) String contentType,
      @NotNull Long sizeBytes) {}

  record UploadResponse(
      UUID id, String uploadUrl, Map<String, String> headers, Instant expiresAt) {}

  record AnalysisRequest(@Size(max = 10_000) String text) {}

  /** Whatever the frontend needs to show the form again. */
  record FormRequest(@NotNull @Size(max = 60_000) String form) {}

  record DamageRequest(@NotBlank String type, String description) {}

  record AssessmentRequest(
      @NotNull LocalDate assessedOn,
      @NotBlank String grade,
      @Size(max = 50) List<@NotNull @Valid DamageRequest> defects,
      String notes) {
    FirstAssessment toAssessment() {
      return new FirstAssessment(
          assessedOn,
          grade,
          defects == null
              ? List.of()
              : defects.stream().map(d -> new Damage(d.type(), d.description())).toList(),
          notes);
    }
  }

  record CymbalRequest(
      @NotNull UUID modelId,
      String nickname,
      String serialNumber,
      Integer weightGrams,
      String weightSource,
      Integer productionYear,
      String finish,
      String markings,
      String notes) {}

  record DeliveryRequest(
      boolean shipped,
      LocalDate expectedFrom,
      LocalDate expectedBy,
      String carrier,
      String trackingNumber) {
    NewDelivery toDelivery() {
      return new NewDelivery(shipped, expectedFrom, expectedBy, carrier, trackingNumber);
    }
  }

  record AcquisitionRequest(
      @NotBlank String source,
      String sourceName,
      @PastOrPresent LocalDate acquiredOn,
      String currency,
      @PositiveOrZero BigDecimal price,
      @PositiveOrZero BigDecimal shipping,
      @PositiveOrZero BigDecimal feesAndTaxes,
      String seller,
      String listingUrl,
      String advertisedCondition,
      String notes,
      @Valid DeliveryRequest delivery) {
    NewAcquisition toAcquisition() {
      return new NewAcquisition(
          source,
          sourceName,
          acquiredOn,
          currency,
          price,
          shipping,
          feesAndTaxes,
          seller,
          listingUrl,
          advertisedCondition,
          notes,
          delivery == null ? null : delivery.toDelivery());
    }
  }

  /** The value the owner ended up with, or null when the suggestion was not used. */
  record DecisionRequest(@NotNull UUID proposalId, @Size(max = 4000) String finalValue) {}

  record ConfirmationRequest(
      @NotNull @Valid CymbalRequest details,
      @Valid AssessmentRequest initialAssessment,
      @Valid AcquisitionRequest acquisition,
      @NotNull @Size(max = 100) List<@NotNull @Valid DecisionRequest> decisions,
      Boolean prepareListing) {}

  /** The listing is null unless one was asked for. */
  record ConfirmedResponse(UUID cymbalId, UUID listingId) {}

  record NewsRequest(@NotNull UUID cymbalId) {}

  private final IngestionService ingestions;

  IngestionController(IngestionService ingestions) {
    this.ingestions = ingestions;
  }

  @GetMapping
  Overview overview() {
    return ingestions.overview();
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  StartedResponse start() {
    return new StartedResponse(ingestions.start());
  }

  @GetMapping("/{id}")
  SessionView session(@PathVariable UUID id) {
    return ingestions.view(id);
  }

  @PostMapping("/{id}/files")
  @ResponseStatus(HttpStatus.CREATED)
  UploadResponse allowUpload(@PathVariable UUID id, @Valid @RequestBody FileRequest request) {
    Permission permission =
        ingestions.allowUpload(
            id, request.kind(), request.fileName(), request.contentType(), request.sizeBytes());
    return new UploadResponse(
        permission.mediaId(), permission.uploadUrl(), permission.headers(), permission.expiresAt());
  }

  /** Sends the files to the AI provider. The suggestions appear in the session later. */
  @PostMapping("/{id}/analysis")
  @ResponseStatus(HttpStatus.ACCEPTED)
  void analyze(@PathVariable UUID id, @Valid @RequestBody AnalysisRequest request, Locale locale) {
    ingestions.analyze(id, request.text(), OwnerLanguage.of(locale));
  }

  @PutMapping("/{id}/form")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void keepForm(@PathVariable UUID id, @Valid @RequestBody FormRequest request) {
    ingestions.keepForm(id, request.form());
  }

  /** The only way from a draft into the collection. */
  @PostMapping("/{id}/confirmation")
  @ResponseStatus(HttpStatus.CREATED)
  ConfirmedResponse confirm(
      @PathVariable UUID id, @Valid @RequestBody ConfirmationRequest request, Locale locale) {
    CymbalRequest details = request.details();
    AssessmentRequest assessment = request.initialAssessment();
    // Not a collector, because those reject null values.
    Map<UUID, String> finalValues = new HashMap<>();
    request.decisions().forEach(each -> finalValues.put(each.proposalId(), each.finalValue()));
    Confirmed confirmed =
        ingestions.confirm(
            id,
            new NewCymbal(
                details.modelId(),
                details.nickname(),
                details.serialNumber(),
                details.weightGrams(),
                details.weightSource(),
                details.productionYear(),
                details.finish(),
                details.markings(),
                details.notes(),
                assessment == null ? null : assessment.toAssessment()),
            request.acquisition() == null ? null : request.acquisition().toAcquisition(),
            finalValues,
            Boolean.TRUE.equals(request.prepareListing()) ? locale : null);
    return new ConfirmedResponse(confirmed.cymbalId(), confirmed.listingId());
  }

  /** For a later email about an order: its news go to the cymbal, and the draft is finished. */
  @PostMapping("/{id}/delivery-news")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void applyNews(@PathVariable UUID id, @Valid @RequestBody NewsRequest request) {
    ingestions.applyNews(id, request.cymbalId());
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void discard(@PathVariable UUID id) {
    ingestions.discard(id);
  }
}
