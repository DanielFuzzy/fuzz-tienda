package com.cymbalvault.studio.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class StudioPhotoTest {

  /** What the service measured on the reference photos of issue 25. */
  private static final Measurements FRONT =
      new Measurements(1206, 1206, 0.64, 0.93, 0.994, true, 1.33, 0xf1f0e2decece8f1fL);

  private static final Measurements ISOMETRIC =
      new Measurements(1206, 1204, 0.58, 0.92, 0.87, true, 1.35, 0xc8fcdad8dadc1c0eL);
  private static final Measurements EDGE =
      new Measurements(1206, 1201, 0.58, null, null, false, 1.85, 0xc6e7e2f0f3873f66L);

  @Test
  void onlyWhatCanBeMeasuredIsSuggested() {
    assertThat(cutOut(ISOMETRIC).view()).isEqualTo(StudioView.ISOMETRIC);
    assertThat(cutOut(FRONT).view()).as("could also be the back").isNull();
    assertThat(cutOut(EDGE).view()).isNull();
  }

  @Test
  void ownerDecidesAndCanCorrectTheView() {
    StudioPhoto photo = cutOut(FRONT);
    assertThat(photo.status()).isEqualTo(StudioStatus.NEEDS_REVIEW);
    photo.accept(StudioView.FRONT);
    photo.accept(StudioView.BACK);
    assertThat(photo.view()).isEqualTo(StudioView.BACK);
    assertThat(photo.status()).isEqualTo(StudioStatus.ACCEPTED);
  }

  @Test
  void wholeViewsAndCloseUpsAreNotMixedUp() {
    assertThatThrownBy(() -> cutOut(EDGE).accept(StudioView.FRONT))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> cutOut(FRONT).accept(StudioView.DETAIL_EDGE))
        .isInstanceOf(RuleViolationException.class);
  }

  @Test
  void emptyResultFailsAndCanBeTriedAgain() {
    StudioPhoto photo = cutOut(new Measurements(1206, 1206, 0.01, null, null, false, 1, 0));
    assertThat(photo.status()).isEqualTo(StudioStatus.FAILED);
    assertThatThrownBy(() -> photo.accept(StudioView.FRONT)).isInstanceOf(ConflictException.class);
    photo.retry();
    assertThat(photo.status()).isEqualTo(StudioStatus.ANALYZING);
    assertThat(photo.failure()).isNull();
    assertThatThrownBy(photo::reject).isInstanceOf(ConflictException.class);
  }

  @Test
  void namesEveryReasonToLookClosely() {
    assertThat(FRONT.concerns()).isEmpty();
    assertThat(EDGE.concerns()).isEmpty();
    assertThat(new Measurements(800, 700, 0.5, 0.8, 0.99, false, 4, 0).concerns())
        .containsExactly(
            Concern.RIM_PARTLY_HIDDEN,
            Concern.HOLE_NOT_FOUND,
            Concern.SOFT_EDGE,
            Concern.SMALL_PHOTO);
    assertThat(FRONT.looksLike(ISOMETRIC)).isFalse();
    assertThat(FRONT.looksLike(FRONT)).isTrue();
  }

  private static StudioPhoto cutOut(Measurements measured) {
    StudioPhoto photo =
        StudioPhoto.start(
            UUID.randomUUID(), UUID.randomUUID(), Instant.parse("2026-12-24T10:00:00Z"));
    photo.cutOut(measured);
    return photo;
  }
}
