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
                ShotRole.DETAIL, logo.photoId(),
                ShotRole.PLAYING, angled.photoId()));
  }

  @Test
  void whatNoPhotoShowsIsLeftOut() {
    // One photo from the front is enough for the hero and the area around its bell, never more.
    assertThat(ShotPlan.of(List.of(front)))
        .isEqualTo(
            Map.of(
                ShotRole.HERO, front.photoId(),
                ShotRole.DETAIL, front.photoId(),
                ShotRole.PLAYING, front.photoId()));
    assertThat(ShotPlan.of(List.of(back))).containsOnlyKeys(ShotRole.REVERSE);
    assertThat(ShotPlan.of(List.of(angled))).containsOnlyKeys(ShotRole.HERO, ShotRole.PLAYING);
    assertThat(ShotPlan.of(List.of(flat)))
        .containsOnlyKeys(ShotRole.SIDE_PROFILE, ShotRole.PLAYING);
    assertThat(ShotPlan.of(List.of())).isEmpty();
  }

  @Test
  void aCymbalIsPlayedInThePhotoTakenMostLikeADrummerSeesIt() {
    Candidate steep = photo(StudioView.ISOMETRIC, 0.92, 3000);
    Candidate drummer = photo(StudioView.ISOMETRIC, 0.65, 1500);
    assertThat(ShotPlan.of(List.of(sharperFront, steep, flat, back, drummer)))
        .containsEntry(ShotRole.PLAYING, drummer.photoId())
        .containsEntry(ShotRole.HERO, sharperFront.photoId());
    assertThat(ShotPlan.of(List.of(sharperFront, steep, flat)))
        .as("nothing better, so the closest one")
        .containsEntry(ShotRole.PLAYING, steep.photoId());
    assertThat(ShotPlan.of(List.of(back, logo))).doesNotContainKey(ShotRole.PLAYING);
    assertThat(ShotPlan.suits(ShotRole.PLAYING, back)).isFalse();
  }

  @Test
  void aCymbalThatFacesTheFloorCouldNotBeOnAStand() {
    Candidate down = seen(0.7, 270, true);
    Candidate up = seen(0.8, 90, true);
    Candidate unclear = seen(0.75, 90, false);
    assertThat(ShotPlan.of(List.of(down, unclear, up)))
        .containsEntry(ShotRole.PLAYING, up.photoId());
  }

  private static Candidate seen(double roundness, double towards, boolean holeFound) {
    Sight sight =
        new Sight(new Pose(roundness, towards, 0, 0, holeFound), Light.LEFT, Warmth.NEUTRAL);
    return new Candidate(UUID.randomUUID(), StudioView.ISOMETRIC, roundness, 1500, sight);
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
    return new Candidate(UUID.randomUUID(), view, roundness, pixels, null);
  }
}
