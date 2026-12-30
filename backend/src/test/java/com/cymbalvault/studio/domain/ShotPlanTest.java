package com.cymbalvault.studio.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.cymbalvault.studio.domain.ShotPlan.Candidate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ShotPlanTest {

  private final Candidate front = photo(StudioView.FRONT, 0.99, 900);
  private final Candidate sharperFront = photo(StudioView.FRONT, 0.99, 2000);
  private final Candidate angled = photo(StudioView.ISOMETRIC, 0.7, 1000);
  private final Candidate flat = photo(StudioView.ISOMETRIC, 0.2, 1000);
  private final Candidate back = photo(StudioView.BACK, 0.99, 1000);
  private final Candidate logo = photo(StudioView.DETAIL_LOGO, null, 1000);

  @Test
  void everyPictureComesFromAPhotoThatShowsIt() {
    assertThat(ShotPlan.of(List.of(front, sharperFront, angled, flat, back, logo)))
        .isEqualTo(
            Map.of(
                ShotRole.HERO, sharperFront.photoId(),
                ShotRole.ALTERNATE, angled.photoId(),
                ShotRole.REVERSE, back.photoId(),
                ShotRole.SIDE_PROFILE, flat.photoId(),
                ShotRole.DETAIL, logo.photoId()));
  }

  @Test
  void whatNoPhotoShowsIsLeftOut() {
    // One photo from the front is enough for the hero and the area around its bell, never more.
    assertThat(ShotPlan.of(List.of(front)))
        .isEqualTo(Map.of(ShotRole.HERO, front.photoId(), ShotRole.DETAIL, front.photoId()));
    assertThat(ShotPlan.of(List.of(back))).containsOnlyKeys(ShotRole.REVERSE);
    assertThat(ShotPlan.of(List.of(angled))).containsOnlyKeys(ShotRole.HERO);
    assertThat(ShotPlan.of(List.of(flat))).containsOnlyKeys(ShotRole.SIDE_PROFILE);
    assertThat(ShotPlan.of(List.of())).isEmpty();
  }

  @Test
  void theOwnerCannotCallABackAFront() {
    assertThat(ShotPlan.suits(ShotRole.REVERSE, front)).isFalse();
    assertThat(ShotPlan.suits(ShotRole.ALTERNATE, back)).isFalse();
    assertThat(ShotPlan.suits(ShotRole.HERO, logo)).isFalse();
    assertThat(ShotPlan.suits(ShotRole.SIDE_PROFILE, angled)).isTrue();
    assertThat(ShotPlan.suits(ShotRole.DETAIL, angled)).isFalse();
  }

  private static Candidate photo(StudioView view, Double roundness, double pixels) {
    return new Candidate(UUID.randomUUID(), view, roundness, pixels);
  }
}
