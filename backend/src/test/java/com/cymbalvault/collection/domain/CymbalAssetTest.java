package com.cymbalvault.collection.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.collection.api.ConditionAssessed;
import com.cymbalvault.collection.api.CymbalArchived;
import com.cymbalvault.collection.api.CymbalDetailsUpdated;
import com.cymbalvault.collection.api.CymbalRegistered;
import com.cymbalvault.collection.api.CymbalRestored;
import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.DomainException;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CymbalAssetTest {

  private static final Instant NOW = Instant.parse("2026-03-10T20:00:00Z");
  private static final LocalDate TODAY = LocalDate.of(2026, 3, 10);
  private static final UUID MODEL = UUID.randomUUID();

  @Test
  void twoCymbalsOfTheSameModelAreDifferentAssets() {
    CymbalAsset first = CymbalAsset.register(details("Left"), NOW);
    CymbalAsset second = CymbalAsset.register(details("Left"), NOW);

    assertThat(first.id()).isNotEqualTo(second.id());
    assertThat(first.details()).isEqualTo(second.details());
  }

  @Test
  void registrationRaisesOneEventThatIsPulledOnce() {
    CymbalAsset cymbal = CymbalAsset.register(details(null), NOW);

    assertThat(cymbal.pullEvents())
        .singleElement()
        .isInstanceOfSatisfying(
            CymbalRegistered.class,
            event -> {
              assertThat(event.cymbalId()).isEqualTo(cymbal.id());
              assertThat(event.modelId()).isEqualTo(MODEL);
              assertThat(event.occurredAt()).isEqualTo(NOW);
            });
    assertThat(cymbal.pullEvents()).isEmpty();
  }

  @Test
  void updatingKeepsTheIdentityAndOnlyRaisesAnEventForARealChange() {
    CymbalAsset cymbal = registered();
    UUID id = cymbal.id();

    cymbal.updateDetails(details("Old faithful"), NOW);
    assertThat(cymbal.pullEvents()).hasExactlyElementsOfTypes(CymbalDetailsUpdated.class);

    cymbal.updateDetails(details("  Old faithful "), NOW);
    assertThat(cymbal.pullEvents()).isEmpty();
    assertThat(cymbal.id()).isEqualTo(id);
  }

  @Test
  void archivedCymbalRejectsChangesUntilRestored() {
    CymbalAsset cymbal = registered();
    cymbal.archive(ArchiveReason.SOLD, NOW);

    assertThat(cymbal.status()).isEqualTo(CymbalStatus.ARCHIVED);
    assertCode("cymbal_archived", () -> cymbal.updateDetails(details("x"), NOW));
    assertCode("cymbal_archived", () -> cymbal.archive(ArchiveReason.LOST, NOW));
    assertCode("cymbal_archived", () -> assess(cymbal, TODAY, ConditionGrade.GOOD, List.of()));

    cymbal.restore(NOW);
    cymbal.updateDetails(details("x"), NOW);

    assertThat(cymbal.status()).isEqualTo(CymbalStatus.IN_COLLECTION);
    assertThat(cymbal.pullEvents())
        .hasExactlyElementsOfTypes(
            CymbalArchived.class, CymbalRestored.class, CymbalDetailsUpdated.class);
  }

  @Test
  void onlyAnArchivedCymbalCanBeRestored() {
    assertCode("cymbal_not_archived", () -> registered().restore(NOW));
  }

  @Test
  void staleVersionIsAConflict() {
    CymbalAsset cymbal =
        CymbalAsset.reconstitute(UUID.randomUUID(), details(null), NOW, null, null, 3);

    cymbal.requireVersion(3);
    assertThatThrownBy(() -> cymbal.requireVersion(2)).isInstanceOf(ConflictException.class);
  }

  @Test
  void assessmentBelongsToTheCymbalAndRaisesAnEvent() {
    CymbalAsset cymbal = registered();

    ConditionAssessment assessment =
        assess(
            cymbal,
            TODAY,
            ConditionGrade.FAIR,
            List.of(new Defect(DefectType.CRACK, "2 cm, edge")));

    assertThat(assessment.cymbalId()).isEqualTo(cymbal.id());
    assertThat(cymbal.pullEvents())
        .singleElement()
        .isInstanceOfSatisfying(
            ConditionAssessed.class,
            event -> assertThat(event.assessmentId()).isEqualTo(assessment.id()));
  }

  @Test
  void assessmentCannotBeInTheFutureInAnyTimeZone() {
    CymbalAsset cymbal = registered();

    // At 20:00 UTC it is already tomorrow in Auckland, but nowhere the day after.
    assess(cymbal, TODAY.plusDays(1), ConditionGrade.GOOD, List.of());
    assertCode(
        "assessment_in_future",
        () -> assess(cymbal, TODAY.plusDays(2), ConditionGrade.GOOD, List.of()));
  }

  @Test
  void mintExcludesDefects() {
    assertCode(
        "mint_with_defects",
        () ->
            assess(
                registered(),
                TODAY,
                ConditionGrade.MINT,
                List.of(new Defect(DefectType.SCRATCH, null))));
  }

  private static void assertCode(String code, Runnable action) {
    assertThatThrownBy(action::run)
        .isInstanceOfSatisfying(
            RuleViolationException.class,
            exception -> assertThat(((DomainException) exception).code()).isEqualTo(code));
  }

  private static ConditionAssessment assess(
      CymbalAsset cymbal, LocalDate date, ConditionGrade grade, List<Defect> defects) {
    return cymbal.assessCondition(date, grade, defects, null, NOW);
  }

  private static CymbalAsset registered() {
    CymbalAsset cymbal = CymbalAsset.register(details(null), NOW);
    cymbal.pullEvents();
    return cymbal;
  }

  private static CymbalDetails details(String nickname) {
    return new CymbalDetails(MODEL, nickname, null, null, null);
  }
}
