package com.cymbalvault.sounds.domain;

import static com.cymbalvault.sounds.domain.Readiness.INCOMPLETE;
import static com.cymbalvault.sounds.domain.Readiness.NEEDS_REVIEW;
import static com.cymbalvault.sounds.domain.Readiness.NO_RECORDINGS;
import static com.cymbalvault.sounds.domain.Readiness.READY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.sounds.domain.Recording.CaptureMethod;
import com.cymbalvault.sounds.domain.Recording.Facts;
import com.cymbalvault.sounds.domain.Recording.Origin;
import com.cymbalvault.sounds.domain.Take.Result;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RecordingTest {

  private static final Instant NOW = Instant.parse("2026-12-30T10:00:00Z");
  private static final Facts FACTS = new Facts("pcm_s24le", 48_000, 24, 1, 5.0);
  private static final Result RESULT =
      new Result(
          0, 5, 0, -3, -1, null, Set.of(), 5, 48_000, 1, 9, "a", List.of(1), List.of(1), 1, "");

  private final CategoryUse closed = use("HIHAT_CLOSED", true, true);
  private final CategoryUse open = use("HIHAT_OPEN", true, true);
  private final CategoryUse chick = use("HIHAT_FOOT_CHICK", false, true);
  private final List<CategoryUse> uses = List.of(closed, open, chick);

  @Test
  void onlyAnApprovedVersionIsHeard() {
    Recording recording = recording(closed);
    assertThat(recording.live()).isFalse();
    UUID first = recording.latest().id();
    assertThatThrownBy(() -> recording.approve(first, "owner", NOW))
        .isInstanceOf(ConflictException.class);
    prepare(recording);
    assertThat(recording.status()).isEqualTo(RecordingStatus.NEEDS_REVIEW);
    assertThat(recording.live()).isFalse();
    recording.approve(first, "owner", NOW);
    assertThat(recording.approved().orElseThrow().id()).isEqualTo(first);
    assertThat(recording.decidedBy()).isEqualTo("owner");
  }

  @Test
  void preparingAgainNeverTouchesWhatIsHeard() {
    Recording recording = approved(closed);
    UUID first = recording.approvedTake();
    recording.again(0.5, 3.0, NOW);
    assertThat(recording.approvedTake()).isEqualTo(first);
    assertThatThrownBy(() -> recording.again(null, null, NOW))
        .isInstanceOf(ConflictException.class);
    recording.begin();
    recording.fail("No");
    assertThat(recording.approvedTake()).isEqualTo(first);

    recording.again(0.5, 3.0, NOW);
    prepare(recording);
    assertThat(recording.takes()).hasSize(3);
    recording.reject("owner", NOW);
    assertThat(recording.status()).as("the first one stays").isEqualTo(RecordingStatus.APPROVED);
    assertThat(recording.approvedTake()).isEqualTo(first);
    recording.approve(recording.latest().id(), "owner", NOW);
    assertThat(recording.approvedTake()).isNotEqualTo(first);
    recording.reject("owner", NOW);
    assertThat(recording.live()).isFalse();
    assertThat(recording.status()).isEqualTo(RecordingStatus.REJECTED);
  }

  @Test
  void impossibleCutsAreRefused() {
    Recording recording = approved(closed);
    for (Double[] cut :
        new Double[][] {{3.0, 2.0}, {-1.0, 2.0}, {4.95, null}, {1.0, 1.05}, {Double.NaN, 2.0}}) {
      assertThatThrownBy(() -> recording.again(cut[0], cut[1], NOW))
          .isInstanceOf(RuleViolationException.class);
    }
    recording.again(1.0, null, NOW);
  }

  @Test
  void whatIsPublicStaysInItsCategory() {
    Recording recording = approved(closed);
    Origin said = new Origin(null, null, "RØDE NT1 Signature Series", " ", null);
    recording.describe(closed.category().id(), said);
    assertThat(recording.origin().microphone()).isEqualTo("RØDE NT1 Signature Series");
    assertThat(recording.origin().audioInterface()).isNull();
    assertThat(recording.origin().method()).isEqualTo(CaptureMethod.UPLOAD);
    assertThatThrownBy(() -> recording.describe(open.category().id(), said))
        .isInstanceOf(RuleViolationException.class);
    recording.reject("owner", NOW);
    recording.describe(open.category().id(), said);
    assertThat(recording.categoryId()).isEqualTo(open.category().id());
  }

  @Test
  void readinessFollowsFromWhatIsThere() {
    assertThat(Readiness.of(uses, List.of())).isEqualTo(NO_RECORDINGS);
    assertThat(Readiness.of(uses, List.of(approved(closed)))).isEqualTo(INCOMPLETE);
    assertThat(Readiness.of(uses, List.of(approved(closed), recording(open))))
        .isEqualTo(NEEDS_REVIEW);
    assertThat(Readiness.of(uses, List.of(approved(closed), approved(open)))).isEqualTo(READY);
    Recording rejected = recording(open);
    prepare(rejected);
    rejected.reject("owner", NOW);
    assertThat(Readiness.of(uses, List.of(approved(closed), rejected))).isEqualTo(INCOMPLETE);
    // Only what is optional is waiting.
    assertThat(Readiness.of(uses, List.of(approved(closed), approved(open), recording(chick))))
        .isEqualTo(READY);
  }

  @Test
  void readinessFollowsTheCategoriesOfTheOwner() {
    List<Recording> one = List.of(approved(closed));
    assertThat(Readiness.of(List.of(closed, use("HIHAT_OPEN", true, false)), one)).isEqualTo(READY);
    assertThat(Readiness.of(List.of(), one)).as("nothing set up").isEqualTo(READY);
    assertThat(Readiness.of(List.of(), List.of(recording(closed)))).isEqualTo(NEEDS_REVIEW);
  }

  @Test
  void strikePointsAreOnTheCymbal() {
    Category bell = closed.category();
    assertThatThrownBy(() -> new CategoryUse(bell, true, 1, true, 1.2, 0.5))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> new CategoryUse(bell, true, 1, true, 0.5, null))
        .isInstanceOf(RuleViolationException.class);
  }

  private static CategoryUse use(String key, boolean required, boolean active) {
    return new CategoryUse(
        new Category(UUID.randomUUID(), key, key, true), required, 1, active, null, null);
  }

  private static Recording recording(CategoryUse use) {
    return Recording.of(
        UUID.randomUUID(),
        use.category().id(),
        UUID.randomUUID(),
        new Origin(CaptureMethod.UPLOAD, null, null, null, null),
        "owner",
        NOW);
  }

  private static void prepare(Recording recording) {
    recording.begin();
    recording.finished(FACTS, RESULT);
  }

  private static Recording approved(CategoryUse use) {
    Recording recording = recording(use);
    prepare(recording);
    recording.approve(recording.latest().id(), "owner", NOW);
    return recording;
  }
}
