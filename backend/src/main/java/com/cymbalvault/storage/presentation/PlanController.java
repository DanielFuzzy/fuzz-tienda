package com.cymbalvault.storage.presentation;

import com.cymbalvault.storage.application.PlacementChecklist;
import com.cymbalvault.storage.application.PlanQueries;
import com.cymbalvault.storage.application.PlanService;
import com.cymbalvault.storage.application.PlanViews.OpenPlanView;
import com.cymbalvault.storage.application.PlanViews.PlacedView;
import com.cymbalvault.storage.application.PlanViews.PlanView;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/storage/plans")
@Tag(name = "Placement plans", description = "Proposed places for cymbals registered together")
class PlanController {

  /** Without an index the best position in the column is taken. */
  record PlaceRequest(
      @NotNull UUID drawerId,
      @NotNull @Min(1) @Max(8) Integer compartment,
      @Min(0) Integer frontToBack) {}

  record PlacementsRequest(@NotEmpty @Size(max = 100) List<@NotNull UUID> cymbals) {}

  private final PlanService plans;
  private final PlanQueries queries;
  private final PlacementChecklist checklist;

  PlanController(PlanService plans, PlanQueries queries, PlacementChecklist checklist) {
    this.plans = plans;
    this.queries = queries;
    this.checklist = checklist;
  }

  /** Plans with registered cymbals that are not put away yet. */
  @GetMapping
  List<OpenPlanView> unfinished() {
    return queries.unfinished();
  }

  @GetMapping("/{planId}")
  PlanView plan(@PathVariable UUID planId) {
    return queries.view(planId);
  }

  /** Calculates the places again, except the ones the owner has chosen. */
  @PostMapping("/{planId}/calculation")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void recalculate(@PathVariable UUID planId) {
    plans.recalculate(planId);
  }

  /** The owner prefers another place for this cymbal. The others keep theirs. */
  @PutMapping("/{planId}/cymbals/{key}/place")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void choose(
      @PathVariable UUID planId, @PathVariable UUID key, @Valid @RequestBody PlaceRequest request) {
    plans.choose(planId, key, request.drawerId(), request.compartment(), request.frontToBack());
  }

  /** Back to the suggestion. */
  @DeleteMapping("/{planId}/cymbals/{key}/place")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void release(@PathVariable UUID planId, @PathVariable UUID key) {
    plans.release(planId, key);
  }

  /** Confirms that these cymbals physically stand in their planned places. */
  @PostMapping("/{planId}/placements")
  List<PlacedView> confirm(
      @PathVariable UUID planId, @Valid @RequestBody PlacementsRequest request) {
    return checklist.confirm(planId, request.cymbals());
  }

  /** The owner puts the rest away without this plan. The cymbals stay registered. */
  @DeleteMapping("/{planId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void cancel(@PathVariable UUID planId) {
    plans.cancel(planId);
  }
}
