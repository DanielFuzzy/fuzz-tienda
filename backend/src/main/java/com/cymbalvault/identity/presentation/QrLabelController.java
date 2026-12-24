package com.cymbalvault.identity.presentation;

import com.cymbalvault.identity.application.PreviousLabel;
import com.cymbalvault.identity.application.QrLabelQueries;
import com.cymbalvault.identity.application.QrLabelService;
import com.cymbalvault.identity.application.QrLabelView;
import com.cymbalvault.identity.domain.PublicCode;
import com.cymbalvault.identity.domain.QrOrigin;
import com.cymbalvault.identity.domain.QrPayload;
import com.cymbalvault.identity.domain.QrStatus;
import com.cymbalvault.shared.application.PageResult;
import com.cymbalvault.shared.domain.RuleViolationException;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@Tag(name = "QR labels", description = "Generated and preprinted labels that identify cymbals")
class QrLabelController {

  record GenerateRequest(@Min(1) @Max(60) int count) {}

  record PayloadRequest(@NotNull String payload) {}

  /** The previous label's fate is only needed when the cymbal already has a label. */
  record GenerateForRequest(PreviousLabel previousLabel) {}

  record LinkRequest(@NotNull String payload, PreviousLabel previousLabel) {}

  record AssignRequest(@NotNull UUID cymbalId, PreviousLabel previousLabel) {}

  private final QrLabelService labels;
  private final QrLabelQueries queries;

  QrLabelController(QrLabelService labels, QrLabelQueries queries) {
    this.labels = labels;
    this.queries = queries;
  }

  @GetMapping("/qr-labels")
  PageResult<QrLabelView> list(
      @RequestParam(required = false) QrStatus status,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {
    return queries.list(status, page, size);
  }

  @GetMapping("/qr-labels/{id}")
  QrLabelView label(@PathVariable UUID id) {
    return queries.label(id);
  }

  @PostMapping("/qr-labels/generated")
  @ResponseStatus(HttpStatus.CREATED)
  List<QrLabelView> generate(@Valid @RequestBody GenerateRequest request) {
    return labels.generate(request.count()).stream().map(queries::label).toList();
  }

  @PostMapping("/qr-labels/preprinted")
  @ResponseStatus(HttpStatus.CREATED)
  QrLabelView registerPreprinted(@Valid @RequestBody PayloadRequest request) {
    return queries.label(labels.registerPreprinted(new QrPayload(request.payload())));
  }

  /** A POST, because a payload can be long and does not belong in access logs. */
  @PostMapping("/qr-labels/resolve")
  QrLabelView resolve(@Valid @RequestBody PayloadRequest request) {
    return queries.resolve(new QrPayload(request.payload()));
  }

  @GetMapping("/qr-codes/{code}")
  QrLabelView resolveCode(@PathVariable String code) {
    return queries.resolve(new PublicCode(code));
  }

  @PostMapping("/qr-labels/{id}/assign")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void assign(@PathVariable UUID id, @Valid @RequestBody AssignRequest request) {
    labels.assign(id, request.cymbalId(), request.previousLabel());
  }

  @PostMapping("/qr-labels/{id}/unassign")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void unassign(@PathVariable UUID id) {
    labels.unassign(id);
  }

  @PostMapping("/qr-labels/{id}/lost")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void markLost(@PathVariable UUID id) {
    labels.markLost(id);
  }

  @PostMapping("/qr-labels/{id}/found")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void markFound(@PathVariable UUID id) {
    labels.markFound(id);
  }

  @PostMapping("/qr-labels/{id}/retire")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void retire(@PathVariable UUID id) {
    labels.retire(id);
  }

  @GetMapping(value = "/qr-labels/{id}/image.svg", produces = "image/svg+xml")
  String svg(@PathVariable UUID id) {
    return new QrImage(printable(id).payload()).svg();
  }

  @GetMapping("/qr-labels/{id}/image.png")
  ResponseEntity<byte[]> png(@PathVariable UUID id) {
    QrLabelView label = printable(id);
    String filename = "cymbal-vault-" + label.publicCode() + ".png";
    return ResponseEntity.ok()
        .contentType(MediaType.IMAGE_PNG)
        .header(
            HttpHeaders.CONTENT_DISPOSITION,
            ContentDisposition.attachment().filename(filename).build().toString())
        .body(new QrImage(label.payload()).png());
  }

  /** Answers 204 when the cymbal has no label. */
  @GetMapping("/cymbals/{cymbalId}/qr-label")
  ResponseEntity<QrLabelView> labelOf(@PathVariable UUID cymbalId) {
    return queries
        .labelOf(cymbalId)
        .map(ResponseEntity::ok)
        .orElseGet(() -> ResponseEntity.noContent().build());
  }

  @PostMapping("/cymbals/{cymbalId}/qr-label/generated")
  @ResponseStatus(HttpStatus.CREATED)
  QrLabelView generateFor(
      @PathVariable UUID cymbalId, @Valid @RequestBody GenerateForRequest request) {
    return queries.label(labels.generateFor(cymbalId, request.previousLabel()));
  }

  @PostMapping("/cymbals/{cymbalId}/qr-label/scanned")
  @ResponseStatus(HttpStatus.CREATED)
  QrLabelView linkScanned(@PathVariable UUID cymbalId, @Valid @RequestBody LinkRequest request) {
    return queries.label(
        labels.linkScanned(new QrPayload(request.payload()), cymbalId, request.previousLabel()));
  }

  private QrLabelView printable(UUID id) {
    QrLabelView label = queries.label(id);
    if (label.origin() != QrOrigin.GENERATED) {
      throw new RuleViolationException(
          "label_not_printable", "Only labels generated by the vault can be printed");
    }
    return label;
  }
}
