package com.cymbalvault.studio.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.RuleViolationException;
import java.time.Instant;
import java.util.List;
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

  @Test
  void finishedPictureNeedsABackgroundAndAnApproval() {
    StudioPhoto photo = cutOut(FRONT);
    photo.accept(StudioView.FRONT);
    assertThatThrownBy(() -> photo.compose(new Look(List.of())))
        .isInstanceOf(RuleViolationException.class);

    LookEntry straight = background(LookPart.STRAIGHT);
    photo.compose(new Look(List.of(straight)));
    assertThat(photo.result().backgroundId()).isEqualTo(straight.id());
    assertThat(photo.result().logoId()).isEmpty();
    assertThatThrownBy(photo::approve).isInstanceOf(ConflictException.class);
    assertThatThrownBy(photo::reject).isInstanceOf(ConflictException.class);
    photo.composed();
    UUID first = photo.result().id();
    photo.approve();
    assertThat(photo.status()).isEqualTo(StudioStatus.READY);

    photo.compose(new Look(List.of(straight)));
    assertThat(photo.result().id()).as("another picture").isNotEqualTo(first);
    photo.failComposing("Reason");
    assertThat(photo.status()).as("the cut-out is still good").isEqualTo(StudioStatus.ACCEPTED);
    assertThat(photo.failure()).isEqualTo("Reason");
  }

  @Test
  void angledPhotosPreferTheAngledBackground() {
    LookEntry straight = background(LookPart.STRAIGHT);
    LookEntry angled = background(LookPart.ANGLED);
    assertThat(new Look(List.of(straight)).backgroundFor(StudioView.ISOMETRIC)).contains(straight);
    Look both = new Look(List.of(straight, angled));
    assertThat(both.backgroundFor(StudioView.ISOMETRIC)).contains(angled);
    assertThat(both.backgroundFor(StudioView.BACK)).contains(straight);
    assertThat(new Look(List.of(angled)).backgroundFor(StudioView.FRONT)).isEmpty();
  }

  @Test
  void wholeCymbalHasToFitIntoThePicture() {
    new Placement(0.45, 0.45, 0.9);
    assertThatThrownBy(() -> new Placement(0.4, 0.5, 0.86))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> new Placement(0.5, 0.5, Double.NaN))
        .isInstanceOf(RuleViolationException.class);
  }

  private static LookEntry background(LookPart part) {
    return new LookEntry(
        UUID.randomUUID(), part, UUID.randomUUID(), Placement.USUAL, Instant.EPOCH);
  }

  private static StudioPhoto cutOut(Measurements measured) {
    StudioPhoto photo =
        StudioPhoto.start(
            UUID.randomUUID(), UUID.randomUUID(), Instant.parse("2026-12-24T10:00:00Z"));
    photo.cutOut(measured);
    return photo;
  }
}
