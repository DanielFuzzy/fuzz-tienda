package com.cymbalvault.collection.presentation;

import com.cymbalvault.collection.application.CollectionQueries;
import com.cymbalvault.collection.application.CollectionQueries.AssessmentView;
import com.cymbalvault.collection.application.CollectionQueries.CollectionSummary;
import com.cymbalvault.collection.application.CollectionQueries.CymbalSearch;
import com.cymbalvault.collection.application.CollectionQueries.CymbalSort;
import com.cymbalvault.collection.application.CollectionQueries.CymbalSummary;
import com.cymbalvault.collection.application.CollectionQueries.CymbalView;
import com.cymbalvault.collection.application.CymbalService;
import com.cymbalvault.collection.application.CymbalService.AssessmentData;
import com.cymbalvault.collection.application.WeightEstimates;
import com.cymbalvault.collection.application.WeightEstimates.WeightEstimateView;
import com.cymbalvault.collection.domain.ArchiveReason;
import com.cymbalvault.collection.domain.ConditionGrade;
import com.cymbalvault.collection.domain.CymbalDetails;
import com.cymbalvault.collection.domain.CymbalSpecification;
import com.cymbalvault.collection.domain.CymbalStatus;
import com.cymbalvault.collection.domain.CymbalType;
import com.cymbalvault.collection.domain.Defect;
import com.cymbalvault.collection.domain.DefectType;
import com.cymbalvault.collection.domain.WeightSource;
import com.cymbalvault.shared.application.PageResult;
import com.cymbalvault.shared.domain.NotFoundException;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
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
@Tag(name = "Collection", description = "Physical cymbals and their condition history")
class CymbalController {

  record DetailsRequest(
      @NotNull UUID modelId,
      @Size(max = 120) String nickname,
      @Size(max = 120) String serialNumber,
      @Min(1) @Max(100_000) Integer weightGrams,
      WeightSource weightSource,
      @Min(1600) @Max(9999) Integer productionYear,
      @Size(max = 80) String finish,
      @Size(max = 500) String markings,
      @Size(max = 4000) String notes) {
    CymbalDetails toDetails() {
      return new CymbalDetails(
          modelId,
          nickname,
          serialNumber,
          new CymbalSpecification(weightGrams, weightSource, productionYear, finish, markings),
          notes);
    }
  }

  record DefectRequest(@NotNull DefectType type, @Size(max = 500) String description) {}

  record AssessmentRequest(
      @NotNull LocalDate assessedOn,
      @NotNull ConditionGrade grade,
      @Size(max = 50) List<@NotNull @Valid DefectRequest> defects,
      @Size(max = 4000) String notes) {
    AssessmentData toData() {
      List<Defect> found =
          defects == null
              ? List.of()
              : defects.stream().map(d -> new Defect(d.type(), d.description())).toList();
      return new AssessmentData(assessedOn, grade, found, notes);
    }
  }

  /** The selling price is what the owner wants to ask, in Mexican pesos. */
  record RegisterRequest(
      @NotNull @Valid DetailsRequest details,
      @Valid AssessmentRequest initialAssessment,
      @NotNull BigDecimal sellingPrice) {}

  record UpdateRequest(@NotNull @Valid DetailsRequest details, @NotNull Long version) {}

  /** Without a weight it becomes unknown again. */
  record WeightRequest(@Min(1) @Max(100_000) Integer weightGrams, WeightSource weightSource) {}

  record EstimateRequest(@NotNull @Min(1) @Max(100_000) Integer weightGrams) {}

  record ArchiveRequest(@NotNull ArchiveReason reason) {}

  private final CymbalService cymbals;
  private final CollectionQueries queries;
  private final WeightEstimates estimates;

  CymbalController(CymbalService cymbals, CollectionQueries queries, WeightEstimates estimates) {
    this.cymbals = cymbals;
    this.queries = queries;
    this.estimates = estimates;
  }

  @GetMapping("/collection/summary")
  CollectionSummary summary() {
    return queries.summary();
  }

  @GetMapping("/cymbals")
  PageResult<CymbalSummary> search(
      @RequestParam(required = false) @Size(max = 200) String q,
      @RequestParam(required = false) UUID manufacturerId,
      @RequestParam(required = false) CymbalType type,
      @RequestParam(required = false) ConditionGrade grade,
      @RequestParam(required = false) BigDecimal minDiameter,
      @RequestParam(required = false) BigDecimal maxDiameter,
      @RequestParam(defaultValue = "IN_COLLECTION") CymbalStatus status,
      @RequestParam(defaultValue = "NEWEST") CymbalSort sort,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "24") @Min(1) @Max(100) int size) {
    return queries.search(
        new CymbalSearch(
            q, manufacturerId, type, grade, minDiameter, maxDiameter, status, sort, page, size));
  }

  @PostMapping("/cymbals")
  @ResponseStatus(HttpStatus.CREATED)
  CreatedResponse register(@Valid @RequestBody RegisterRequest request) {
    AssessmentRequest assessment = request.initialAssessment();
    return new CreatedResponse(
        cymbals.register(
            request.details().toDetails(),
            assessment == null ? null : assessment.toData(),
            request.sellingPrice()));
  }

  @GetMapping("/cymbals/{id}")
  CymbalView cymbal(@PathVariable UUID id) {
    return queries
        .cymbal(id)
        .orElseThrow(() -> new NotFoundException("cymbal_not_found", "Cymbal not found"));
  }

  @PutMapping("/cymbals/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void update(@PathVariable UUID id, @Valid @RequestBody UpdateRequest request) {
    cymbals.updateDetails(id, request.version(), request.details().toDetails());
  }

  @PutMapping("/cymbals/{id}/weight")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void recordWeight(@PathVariable UUID id, @Valid @RequestBody WeightRequest request) {
    cymbals.recordWeight(id, request.weightGrams(), request.weightSource());
  }

  @GetMapping("/cymbals/{id}/weight-estimate")
  WeightEstimateView weightEstimate(@PathVariable UUID id) {
    return estimates.of(id);
  }

  /** Refused for a cymbal that was weighed. */
  @PostMapping("/cymbals/{id}/weight-estimate/adoption")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void adoptEstimate(@PathVariable UUID id, @Valid @RequestBody EstimateRequest request) {
    cymbals.adoptEstimatedWeight(id, request.weightGrams());
  }

  @PostMapping("/cymbals/{id}/archive")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void archive(@PathVariable UUID id, @Valid @RequestBody ArchiveRequest request) {
    cymbals.archive(id, request.reason());
  }

  @PostMapping("/cymbals/{id}/restore")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void restore(@PathVariable UUID id) {
    cymbals.restore(id);
  }

  @GetMapping("/cymbals/{id}/condition-assessments")
  List<AssessmentView> conditionHistory(@PathVariable UUID id) {
    cymbal(id);
    return queries.conditionHistory(id);
  }

  @PostMapping("/cymbals/{id}/condition-assessments")
  @ResponseStatus(HttpStatus.CREATED)
  CreatedResponse assess(@PathVariable UUID id, @Valid @RequestBody AssessmentRequest request) {
    return new CreatedResponse(cymbals.assessCondition(id, request.toData()));
  }
}
