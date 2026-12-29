package com.cymbalvault.collection.application;

import com.cymbalvault.collection.domain.ArchiveReason;
import com.cymbalvault.collection.domain.ConditionGrade;
import com.cymbalvault.collection.domain.CymbalStatus;
import com.cymbalvault.collection.domain.CymbalType;
import com.cymbalvault.collection.domain.DefectType;
import com.cymbalvault.collection.domain.WeighedCymbal;
import com.cymbalvault.collection.domain.WeightSource;
import com.cymbalvault.shared.application.PageResult;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Read side of the collection. Returns views shaped for screens and never aggregates. */
public interface CollectionQueries {

  enum CymbalSort {
    NEWEST,
    NAME,
    DIAMETER
  }

  /** Null criteria are not applied. */
  record CymbalSearch(
      String text,
      UUID manufacturerId,
      CymbalType type,
      ConditionGrade grade,
      BigDecimal minDiameter,
      BigDecimal maxDiameter,
      CymbalStatus status,
      CymbalSort sort,
      int page,
      int size) {}

  record ManufacturerView(UUID id, String name, String country, int modelCount) {}

  record ModelView(
      UUID id,
      UUID manufacturerId,
      String manufacturerName,
      String productLine,
      String name,
      CymbalType type,
      BigDecimal diameterInches,
      String alloy,
      int cymbalCount) {}

  record CymbalSummary(
      UUID id,
      String manufacturerName,
      String productLine,
      String modelName,
      CymbalType type,
      BigDecimal diameterInches,
      String nickname,
      String serialNumber,
      ConditionGrade currentGrade,
      CymbalStatus status,
      Instant registeredAt) {}

  record CymbalView(
      UUID id,
      ModelView model,
      String nickname,
      String serialNumber,
      Integer weightGrams,
      WeightSource weightSource,
      Integer productionYear,
      String finish,
      String markings,
      String notes,
      Instant registeredAt,
      CymbalStatus status,
      ArchiveReason archiveReason,
      Instant archivedAt,
      long version) {}

  record DefectView(DefectType type, String description) {}

  record AssessmentView(
      UUID id,
      LocalDate assessedOn,
      ConditionGrade grade,
      List<DefectView> defects,
      String notes,
      Instant recordedAt) {}

  record Count(String label, int count) {}

  record CollectionSummary(
      int cymbals,
      int manufacturers,
      int withoutAssessment,
      List<Count> byManufacturer,
      List<Count> byType) {}

  List<ManufacturerView> manufacturers();

  List<ModelView> models();

  PageResult<CymbalSummary> search(CymbalSearch search);

  Optional<CymbalView> cymbal(UUID id);

  /** Newest observation first. */
  List<AssessmentView> conditionHistory(UUID cymbalId);

  /** Figures for cymbals currently in the collection; archived ones are left out. */
  CollectionSummary summary();

  /** All that were weighed, also those that have left the collection. */
  List<WeighedCymbal> weighed(CymbalType type);
}
