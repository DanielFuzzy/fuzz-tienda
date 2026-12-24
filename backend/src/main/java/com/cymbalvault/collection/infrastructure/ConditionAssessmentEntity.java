package com.cymbalvault.collection.infrastructure;

import com.cymbalvault.collection.domain.ConditionGrade;
import com.cymbalvault.collection.domain.DefectType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

@Entity
@Immutable
@Table(schema = "collection", name = "condition_assessment")
class ConditionAssessmentEntity {

  @Embeddable
  static class DefectEmbeddable {
    @Enumerated(EnumType.STRING)
    DefectType type;

    String description;
  }

  @Id UUID id;
  UUID cymbalId;
  LocalDate assessedOn;

  @Enumerated(EnumType.STRING)
  ConditionGrade grade;

  String notes;
  Instant recordedAt;

  @ElementCollection
  @CollectionTable(
      schema = "collection",
      name = "condition_defect",
      joinColumns = @JoinColumn(name = "assessment_id"))
  @OrderColumn(name = "position")
  List<DefectEmbeddable> defects = new ArrayList<>();
}
