package com.cymbalvault.storage.presentation;

import com.cymbalvault.storage.application.DrawerQueries;
import com.cymbalvault.storage.application.DrawerService;
import com.cymbalvault.storage.application.DrawerViews.CymbalInDrawersView;
import com.cymbalvault.storage.application.DrawerViews.DrawerAdviceView;
import com.cymbalvault.storage.application.DrawerViews.DrawersView;
import com.cymbalvault.storage.application.DrawerViews.MovementView;
import com.cymbalvault.storage.application.DrawerViews.RebalanceView;
import com.cymbalvault.storage.domain.CompartmentLimits;
import com.cymbalvault.storage.domain.DrawerSettings;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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
@Tag(name = "Drawers", description = "The two flight cases with their eight columns each")
class DrawerController {

  record DrawerRequest(
      @NotNull Long version,
      @NotNull @Min(1) @Max(1_000_000) Integer limitGrams,
      @NotNull Boolean limitVerified,
      @Size(max = 2000) String notes) {}

  record CompartmentRequest(
      @NotNull Long version,
      @Min(1) @Max(1_000_000) Integer maxWeightGrams,
      @Min(1) @Max(1000) Integer maxCymbals,
      @DecimalMin("4") @DecimalMax("80") @Digits(integer = 2, fraction = 2)
          BigDecimal maxDiameterInches,
      @Size(max = 2000) String notes) {}

  /** The index counts from 0 at the front, among the other cymbals of the column. */
  record PlacementRequest(
      @NotNull UUID drawerId,
      @NotNull @Min(1) @Max(8) Integer compartment,
      @NotNull @Min(0) Integer frontToBack,
      @NotNull Long drawerVersion,
      @Size(max = 500) String reason) {}

  record MovementRequest(@NotNull Long drawerVersion, @Size(max = 500) String reason) {}

  private final DrawerService drawers;
  private final DrawerQueries queries;

  DrawerController(DrawerService drawers, DrawerQueries queries) {
    this.drawers = drawers;
    this.queries = queries;
  }

  /** Both drawers with all their columns and cymbals. */
  @GetMapping("/storage/drawers")
  DrawersView drawers() {
    return queries.drawers();
  }

  @PutMapping("/storage/drawers/{drawerId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void change(@PathVariable UUID drawerId, @Valid @RequestBody DrawerRequest request) {
    drawers.change(
        drawerId,
        request.version(),
        new DrawerSettings(request.limitGrams(), request.limitVerified(), request.notes()));
  }

  @PutMapping("/storage/drawers/{drawerId}/compartments/{number}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void limit(
      @PathVariable UUID drawerId,
      @PathVariable int number,
      @Valid @RequestBody CompartmentRequest request) {
    drawers.limit(
        drawerId,
        number,
        request.version(),
        new CompartmentLimits(
            request.maxWeightGrams(),
            request.maxCymbals(),
            request.maxDiameterInches(),
            request.notes()));
  }

  /** The one move that would spread the load best, or no content. Nothing is recorded. */
  @GetMapping("/storage/drawers/rebalance")
  ResponseEntity<RebalanceView> rebalance() {
    return queries
        .rebalance()
        .map(ResponseEntity::ok)
        .orElseGet(() -> ResponseEntity.noContent().build());
  }

  /** What was done in the drawers, newest first. */
  @GetMapping("/storage/movements")
  List<MovementView> movements(@RequestParam(defaultValue = "100") @Min(1) @Max(500) int count) {
    return queries.latestMovements(count);
  }

  /** Where the cymbal stands, what is in front of it, and what was done with it. */
  @GetMapping("/cymbals/{cymbalId}/drawer")
  CymbalInDrawersView of(@PathVariable UUID cymbalId) {
    return queries.of(cymbalId);
  }

  /** Only advice: nothing is recorded until the owner confirms a placement. */
  @GetMapping("/cymbals/{cymbalId}/drawer/recommendation")
  DrawerAdviceView recommend(@PathVariable UUID cymbalId) {
    return queries.advise(cymbalId);
  }

  /** Confirms that the cymbal physically stands there: stored, moved or reordered. */
  @PostMapping("/cymbals/{cymbalId}/drawer/placement")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void confirmPlaced(@PathVariable UUID cymbalId, @Valid @RequestBody PlacementRequest request) {
    drawers.confirmPlaced(
        cymbalId,
        request.drawerId(),
        request.compartment(),
        request.frontToBack(),
        request.drawerVersion(),
        request.reason());
  }

  /** Confirms that the cymbal was physically taken out for now. */
  @PostMapping("/cymbals/{cymbalId}/drawer/removal")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void confirmTakenOut(@PathVariable UUID cymbalId, @Valid @RequestBody MovementRequest request) {
    drawers.confirmTakenOut(cymbalId, request.drawerVersion(), request.reason());
  }

  /** Confirms that the cymbal is physically back where it was taken out. */
  @PostMapping("/cymbals/{cymbalId}/drawer/return")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void confirmReturned(@PathVariable UUID cymbalId, @Valid @RequestBody MovementRequest request) {
    drawers.confirmReturned(cymbalId, request.drawerVersion(), request.reason());
  }
}
