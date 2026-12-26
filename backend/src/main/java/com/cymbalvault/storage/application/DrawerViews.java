package com.cymbalvault.storage.application;

import com.cymbalvault.collection.api.CymbalDirectory.CymbalReference;
import com.cymbalvault.storage.domain.CompartmentLimits;
import com.cymbalvault.storage.domain.DrawerAdvisor.Score;
import com.cymbalvault.storage.domain.LoadLevel;
import com.cymbalvault.storage.domain.SideBalance;
import com.cymbalvault.storage.domain.StorageMovement.Kind;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Screen-shaped views of the drawers. Compartments run from C1 to C8, left to right as seen from
 * the front. Cymbals are listed from front to back, and an index counts from 0 at the front.
 */
public interface DrawerViews {

  /** Measured and estimated weights are apart, and cymbals of unknown weight are only counted. */
  record LoadView(
      int cymbals,
      int measuredGrams,
      int estimatedGrams,
      int withMeasuredWeight,
      int withEstimatedWeight,
      int withUnknownWeight) {}

  record StandingCymbalView(
      UUID id,
      String displayName,
      String type,
      BigDecimal diameterInches,
      Integer weightGrams,
      boolean weightMeasured) {}

  /** The share is the used part of the limits, and null when there are none. */
  record CompartmentView(
      UUID id,
      int number,
      CompartmentLimits limits,
      LoadView load,
      LoadLevel level,
      LoadLevel.Basis levelBasis,
      Double share,
      List<StandingCymbalView> cymbals) {}

  record BalanceView(LoadView left, LoadView right, SideBalance.State state, boolean byWeight) {}

  record DrawerView(
      UUID id,
      int number,
      int limitGrams,
      boolean limitVerified,
      String notes,
      long version,
      LoadView load,
      LoadLevel level,
      BalanceView balance,
      List<CompartmentView> compartments) {}

  record TakenOutView(
      CymbalReference cymbal,
      UUID drawerId,
      int drawerNumber,
      int compartment,
      int frontToBack,
      long drawerVersion,
      String reason,
      Instant takenOutAt) {}

  /** Everything the storage page needs. The collection counts all cymbals, stored or not. */
  record DrawersView(
      int collection,
      LoadView load,
      List<DrawerView> drawers,
      List<TakenOutView> takenOut,
      List<CymbalReference> notStored) {}

  /** The cymbals in front have to be moved aside to take this one out. */
  record DrawerPlaceView(
      UUID drawerId,
      int drawerNumber,
      long drawerVersion,
      int compartment,
      int frontToBack,
      int cymbalsInCompartment,
      List<CymbalReference> inFront) {}

  record PlaceView(String unitName, String placeName, Integer frontToBack) {}

  record MovementView(
      CymbalReference cymbal,
      Kind kind,
      PlaceView from,
      PlaceView to,
      String reason,
      Instant occurredAt) {}

  /** The place is null when it is not in a drawer. */
  record CymbalInDrawersView(
      DrawerPlaceView place, TakenOutView takenOut, List<MovementView> movements) {}

  record OptionView(
      UUID drawerId,
      int drawerNumber,
      long drawerVersion,
      int compartment,
      int frontToBack,
      boolean current,
      LoadView drawerBefore,
      LoadView drawerAfter,
      LoadView compartmentBefore,
      LoadView compartmentAfter,
      Score score,
      List<String> reasons) {}

  record RejectedView(int drawerNumber, int compartment, String reason) {}

  /** All possible places, best first. The first one is the recommendation. */
  record DrawerAdviceView(
      StandingCymbalView cymbal,
      List<OptionView> options,
      List<RejectedView> rejections,
      List<String> warnings) {}

  /** One move that would spread the load better. */
  record RebalanceView(StandingCymbalView cymbal, DrawerPlaceView from, OptionView to) {}
}
