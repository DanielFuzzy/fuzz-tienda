package com.cymbalvault.storage.presentation;

import com.cymbalvault.storage.application.StorageQueries;
import com.cymbalvault.storage.application.StorageService;
import com.cymbalvault.storage.application.StorageViews.AdviceView;
import com.cymbalvault.storage.application.StorageViews.CymbalStorageView;
import com.cymbalvault.storage.application.StorageViews.StorageSummary;
import com.cymbalvault.storage.application.StorageViews.UnitView;
import com.cymbalvault.storage.domain.StackSettings;
import com.cymbalvault.storage.domain.UnitDetails;
import com.cymbalvault.storage.domain.UnitKind;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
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
@RequestMapping("/api")
@Tag(name = "Storage", description = "Units, stacks, recommendations and confirmed moves")
class StorageController {

  record CreatedResponse(UUID id) {}

  record UnitRequest(
      @NotBlank @Size(max = 120) String name,
      @NotNull UnitKind kind,
      @Min(1) @Max(1_000_000) Integer maxWeightGrams,
      @Size(max = 2000) String notes) {
    UnitDetails toDetails() {
      return new UnitDetails(name, kind, maxWeightGrams, notes);
    }
  }

  record StackRequest(
      @NotBlank @Size(max = 120) String name,
      @NotNull @Min(1) @Max(100) Integer maxCymbals,
      @DecimalMin("4") @DecimalMax("80") @Digits(integer = 2, fraction = 2)
          BigDecimal maxDiameterInches,
      Set<@NotNull String> allowedTypes,
      @Size(max = 2000) String notes) {
    StackSettings toSettings() {
      return new StackSettings(name, maxCymbals, maxDiameterInches, allowedTypes, notes);
    }
  }

  record CreateUnitRequest(
      @NotNull @Valid UnitRequest unit,
      @Size(max = 20) List<@NotNull @Valid StackRequest> stacks) {}

  record ChangeUnitRequest(@NotNull @Valid UnitRequest unit, @NotNull Long version) {}

  record ChangeStackRequest(@NotNull @Valid StackRequest stack, @NotNull Long version) {}

  record MoveRequest(
      @NotNull UUID stackId, @NotNull @Min(0) Integer position, @NotNull Long unitVersion) {}

  private final StorageService storage;
  private final StorageQueries queries;

  StorageController(StorageService storage, StorageQueries queries) {
    this.storage = storage;
    this.queries = queries;
  }

  @GetMapping("/storage/summary")
  StorageSummary summary() {
    return queries.summary();
  }

  @GetMapping("/storage/units")
  List<UnitView> units() {
    return queries.units();
  }

  @PostMapping("/storage/units")
  @ResponseStatus(HttpStatus.CREATED)
  CreatedResponse createUnit(@Valid @RequestBody CreateUnitRequest request) {
    List<StackRequest> stacks = request.stacks() == null ? List.of() : request.stacks();
    return new CreatedResponse(
        storage.createUnit(
            request.unit().toDetails(), stacks.stream().map(StackRequest::toSettings).toList()));
  }

  @PutMapping("/storage/units/{unitId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void changeUnit(@PathVariable UUID unitId, @Valid @RequestBody ChangeUnitRequest request) {
    storage.changeUnit(unitId, request.version(), request.unit().toDetails());
  }

  @DeleteMapping("/storage/units/{unitId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void removeUnit(@PathVariable UUID unitId) {
    storage.removeUnit(unitId);
  }

  @PostMapping("/storage/units/{unitId}/stacks")
  @ResponseStatus(HttpStatus.CREATED)
  CreatedResponse addStack(@PathVariable UUID unitId, @Valid @RequestBody StackRequest request) {
    return new CreatedResponse(storage.addStack(unitId, request.toSettings()));
  }

  @PutMapping("/storage/units/{unitId}/stacks/{stackId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void changeStack(
      @PathVariable UUID unitId,
      @PathVariable UUID stackId,
      @Valid @RequestBody ChangeStackRequest request) {
    storage.changeStack(unitId, stackId, request.version(), request.stack().toSettings());
  }

  @DeleteMapping("/storage/units/{unitId}/stacks/{stackId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void removeStack(@PathVariable UUID unitId, @PathVariable UUID stackId) {
    storage.removeStack(unitId, stackId);
  }

  @GetMapping("/cymbals/{cymbalId}/storage")
  CymbalStorageView storageOf(@PathVariable UUID cymbalId) {
    return queries.storageOf(cymbalId);
  }

  /** Only advice: nothing is recorded until the owner confirms a move. */
  @GetMapping("/cymbals/{cymbalId}/storage/recommendation")
  AdviceView recommend(@PathVariable UUID cymbalId) {
    return queries.advise(cymbalId);
  }

  /** Confirms that the cymbal physically lies in its new place. */
  @PostMapping("/cymbals/{cymbalId}/storage/moves")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void confirmMove(@PathVariable UUID cymbalId, @Valid @RequestBody MoveRequest request) {
    storage.confirmMove(cymbalId, request.stackId(), request.position(), request.unitVersion());
  }

  /** Confirms that the cymbal was physically taken out. */
  @PostMapping("/cymbals/{cymbalId}/storage/removal")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void confirmTakenOut(@PathVariable UUID cymbalId) {
    storage.confirmTakenOut(cymbalId);
  }
}
