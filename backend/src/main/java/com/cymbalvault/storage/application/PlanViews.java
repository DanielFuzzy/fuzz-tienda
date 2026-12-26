package com.cymbalvault.storage.application;

import com.cymbalvault.storage.application.DrawerViews.LoadView;
import com.cymbalvault.storage.domain.LoadLevel;
import com.cymbalvault.storage.domain.PlacementPlan.Status;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** What a plan proposes. None of it is counted as stored anywhere else. */
public interface PlanViews {

  /**
   * @param frontToBack the index from 0 at the front once everybody of the plan stands there
   * @param companions how many others stand in the column then
   * @param indexNow the index among the cymbals that stand there at this moment
   * @param standingNow how many cymbals stand there at this moment
   */
  record PlannedPlaceView(
      UUID drawerId,
      int drawerNumber,
      int compartment,
      Integer frontToBack,
      int companions,
      int indexNow,
      int standingNow) {}

  record AlternativeView(UUID drawerId, int drawerNumber, int compartment) {}

  /** The place is null while no column can take the cymbal. */
  record PlannedCymbalView(
      UUID key,
      UUID cymbalId,
      String name,
      String type,
      BigDecimal diameterInches,
      Integer weightGrams,
      boolean weightMeasured,
      Instant placedAt,
      PlannedPlaceView place,
      boolean chosenByOwner,
      List<String> reasons,
      List<String> warnings,
      List<AlternativeView> alternatives) {}

  /** The load that is confirmed, and what it would be with everybody in place. */
  record ProjectedColumnView(int number, LoadView confirmed, LoadView projected) {}

  record ProjectedDrawerView(
      UUID drawerId,
      int number,
      int limitGrams,
      boolean limitVerified,
      LoadView confirmed,
      LoadView projected,
      LoadLevel projectedLevel,
      List<ProjectedColumnView> columns) {}

  /**
   * @param outdated whether the drawers or a cymbal have changed since the places were calculated
   */
  record PlanView(
      UUID id,
      Status status,
      boolean outdated,
      List<PlannedCymbalView> cymbals,
      List<ProjectedDrawerView> drawers,
      List<String> warnings) {}

  /** A plan with registered cymbals that are not put away yet. */
  record OpenPlanView(UUID id, Instant createdAt, int waiting, int placed) {}

  /** The problem is null when the cymbal stands in its place now. */
  record PlacedView(UUID key, String problem) {}
}
