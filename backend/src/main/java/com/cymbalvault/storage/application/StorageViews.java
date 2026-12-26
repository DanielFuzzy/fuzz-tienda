package com.cymbalvault.storage.application;

import com.cymbalvault.collection.api.CymbalDirectory.CymbalReference;
import com.cymbalvault.storage.domain.UnitKind;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Screen-shaped views of storage. Positions count from 0 at the bottom. */
public interface StorageViews {

  record StoredCymbalView(UUID id, String displayName, BigDecimal diameterInches) {}

  /** Cymbals are listed from bottom to top. */
  record StackView(
      UUID id,
      String name,
      int maxCymbals,
      BigDecimal maxDiameterInches,
      List<String> allowedTypes,
      String notes,
      List<StoredCymbalView> cymbals) {}

  record UnitView(
      UUID id,
      String name,
      UnitKind kind,
      Integer maxWeightGrams,
      int knownWeightGrams,
      int cymbalsWithoutWeight,
      String notes,
      long version,
      List<StackView> stacks) {}

  record LocationView(
      UUID unitId, String unitName, UUID stackId, String stackName, int position, int stackSize) {}

  record PlacementView(
      String unitName, String stackName, Instant placedAt, Instant endedAt, boolean inDrawer) {}

  /** The location is null when the cymbal is not stored. */
  record CymbalStorageView(LocationView location, List<PlacementView> history) {}

  /** The version belongs to the unit and must come back with the confirmation. */
  record SuggestionView(
      UUID unitId,
      String unitName,
      UUID stackId,
      String stackName,
      int position,
      int othersInStack,
      long unitVersion,
      List<String> reasons) {}

  record RejectionView(String unitName, String stackName, String reason) {}

  /** The first suggestion is the recommendation; the others are alternatives. */
  record AdviceView(List<SuggestionView> suggestions, List<RejectionView> rejections) {}

  record RecentPlacementView(
      CymbalReference cymbal, String unitName, String stackName, Instant placedAt) {}

  /** The stored cymbals include those in the drawers, the capacity is only that of the stacks. */
  record StorageSummary(
      int stored,
      int capacity,
      List<CymbalReference> notStored,
      List<RecentPlacementView> recentlyPlaced) {}
}
