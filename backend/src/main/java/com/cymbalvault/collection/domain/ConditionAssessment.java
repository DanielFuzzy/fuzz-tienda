package com.cymbalvault.collection.domain;

import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.shared.domain.Text;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * One dated observation of a cymbal's condition. Observations are never edited: a correction is a
 * new assessment. Create them through {@link CymbalAsset#assessCondition}.
 */
public record ConditionAssessment(
    UUID id,
    UUID cymbalId,
    LocalDate assessedOn,
    ConditionGrade grade,
    List<Defect> defects,
    String notes,
    Instant recordedAt) {

  public ConditionAssessment {
    if (grade == null) {
      throw new RuleViolationException("grade_required", "Condition grade is required");
    }
    if (assessedOn == null) {
      throw new RuleViolationException("assessment_date_required", "Assessment date is required");
    }
    defects = defects == null ? List.of() : List.copyOf(defects);
    if (grade == ConditionGrade.MINT && !defects.isEmpty()) {
      throw new RuleViolationException(
          "mint_with_defects", "A cymbal with defects cannot be graded mint");
    }
    notes = Text.optional(notes, "Assessment notes", 4000);
  }
}
