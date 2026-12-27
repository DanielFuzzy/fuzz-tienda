package com.cymbalvault.studio.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.studio.domain.Composition.Layout;
import com.cymbalvault.studio.domain.Measurements.Extent;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class StudioPhotoTest {

  /** What the service measured on the reference photos of issue 25. */
  private static final Measurements FRONT =
      new Measurements(1206, 1206, 0.64, 0.93, 0.994, true, 1.33, 0xf1f0e2decece8f1fL, null);

  private static final Measurements ISOMETRIC =
      new Measurements(1206, 1204, 0.58, 0.92, 0.87, true, 1.35, 0xc8fcdad8dadc1c0eL, null);
  private static final Measurements EDGE =
      new Measurements(1206, 1201, 0.58, null, null, false, 1.85, 0xc6e7e2f0f3873f66L, null);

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
    StudioPhoto photo = cutOut(new Measurements(1206, 1206, 0.01, null, null, false, 1, 0, null));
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
    assertThat(new Measurements(800, 700, 0.5, 0.8, 0.99, false, 4, 0, null).concerns())
        .containsExactly(
            Concern.RIM_PARTLY_HIDDEN,
            Concern.HOLE_NOT_FOUND,
            Concern.SOFT_EDGE,
            Concern.SMALL_PHOTO);
    assertThat(FRONT.looksLike(ISOMETRIC)).isFalse();
    assertThat(FRONT.looksLike(FRONT)).isTrue();
  }

  @Test
  void finishedPictureNeedsAnApproval() {
    StudioPhoto photo = cutOut(FRONT);
    assertThatThrownBy(photo::requireReviewed).isInstanceOf(ConflictException.class);
    photo.accept(StudioView.FRONT);

    Composition first = picture(photo);
    photo.compose(first);
    assertThatThrownBy(photo::approve).isInstanceOf(ConflictException.class);
    assertThatThrownBy(photo::reject).isInstanceOf(ConflictException.class);
    photo.composed();
    photo.approve();
    assertThat(photo.status()).isEqualTo(StudioStatus.READY);

    photo.compose(picture(photo));
    assertThat(photo.resultId()).as("another picture").isNotEqualTo(first.id());
    photo.failComposing("Reason");
    assertThat(photo.status()).as("the cut-out is still good").isEqualTo(StudioStatus.ACCEPTED);
    assertThat(photo.failure()).isEqualTo("Reason");
    photo.compose(first);
    assertThat(photo.resultId()).as("the earlier one again").isEqualTo(first.id());
  }

  @Test
  void pairIsOneObjectAndNoFaceOfTheCymbal() {
    StudioPhoto photo =
        StudioPhoto.start(UUID.randomUUID(), UUID.randomUUID(), true, Instant.EPOCH);
    Extent extent = new Extent(576.0, 956, 606, 0.5, 1.12, 0.0);
    photo.cutOut(new Measurements(1300, 900, 0.4, 0.99, 0.99, true, 1, 0, extent));
    photo.accept(StudioView.FRONT);
    assertThat(photo.showsASide()).isFalse();
    assertThat(photo.measurements().concerns()).containsExactly(Concern.PAIR_SIZES_DIFFER);
    Subject subject = photo.subject(BigDecimal.valueOf(14));
    assertThat(subject.profile()).isEqualTo(Profile.HI_HAT_PAIR_OVERLAPPED);
    assertThat(subject.width()).isCloseTo(1.66, within(0.01));
    assertThat(subject.height()).isCloseTo(1.05, within(0.01));
    assertThat(cutOut(EDGE).profile()).isEqualTo(Profile.DETAIL);
  }

  @Test
  void onlyAClearMainPhotoIsTakenAsTheFrontWithoutAsking() {
    StudioPhoto photo = automatic(FRONT);
    assertThat(photo.acceptByItself()).isTrue();
    assertThat(photo.showsTheFront()).isTrue();
    assertThat(photo.automatic()).isTrue();
    photo.accept(StudioView.BACK);
    assertThat(photo.automatic()).as("the owner has decided").isFalse();

    assertThat(cutOut(FRONT).acceptByItself()).as("chosen by the owner").isFalse();
    assertThat(automatic(ISOMETRIC).acceptByItself()).isFalse();
    assertThat(automatic(EDGE).acceptByItself()).isFalse();
    Extent secondCymbal = new Extent(500.0, 510, 505, 0.5, null, 0.4);
    Measurements lost = new Measurements(1206, 1206, 0.3, 0.93, 0.99, true, 1, 0, secondCymbal);
    assertThat(lost.concerns()).containsExactly(Concern.MUCH_LEFT_OUT);
    assertThat(automatic(lost).acceptByItself()).isFalse();
    assertThat(automatic(lost).status()).isEqualTo(StudioStatus.NEEDS_REVIEW);
  }

  @Test
  void darkPhotosAreNamedInsteadOfBrightened() {
    Extent dark = new Extent(1000.0, 1000, 1000, 0.1, null, 0.0);
    assertThat(new Measurements(1206, 1206, 0.6, 0.93, 0.99, true, 1, 0, dark).concerns())
        .containsExactly(Concern.DARK_PHOTO);
  }

  @Test
  void wholeCymbalHasToFitIntoThePicture() {
    new Placement(0.45, 0.45, 0.9);
    assertThatThrownBy(() -> new Placement(0.4, 0.5, 0.86))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> new Placement(0.5, 0.5, Double.NaN))
        .isInstanceOf(RuleViolationException.class);
  }

  private static Composition picture(StudioPhoto photo) {
    return new Composition(
        UUID.randomUUID(),
        photo.id(),
        UUID.randomUUID(),
        Optional.empty(),
        new Layout(0.5, 0.5, 0.8, 0, 0, 0, 1, Light.LEFT),
        1,
        true,
        Instant.EPOCH);
  }

  private static StudioPhoto automatic(Measurements measured) {
    StudioPhoto photo =
        StudioPhoto.startAutomatically(UUID.randomUUID(), UUID.randomUUID(), Instant.EPOCH);
    photo.cutOut(measured);
    return photo;
  }

  private static StudioPhoto cutOut(Measurements measured) {
    StudioPhoto photo =
        StudioPhoto.start(
            UUID.randomUUID(), UUID.randomUUID(), false, Instant.parse("2026-12-24T10:00:00Z"));
    photo.cutOut(measured);
    return photo;
  }
}
