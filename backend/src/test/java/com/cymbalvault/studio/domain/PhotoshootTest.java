package com.cymbalvault.studio.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cymbalvault.shared.domain.ConflictException;
import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.studio.domain.Shot.Box;
import com.cymbalvault.studio.domain.Shot.Made;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PhotoshootTest {

  private static final Instant NOW = Instant.parse("2026-12-30T10:00:00Z");
  private static final Made MADE =
      new Made(1600, 2000, 1, "a", "b", Stand.BOOM, new Box(0.1, 0.1, 0.8, 0.6), 1, "c", null);

  private final UUID front = UUID.randomUUID();
  private final UUID back = UUID.randomUUID();
  private final Photoshoot shoot =
      Photoshoot.plan(
          UUID.randomUUID(),
          ShootStyle.DARK_PREMIUM,
          Stand.BOOM,
          Map.of(ShotRole.HERO, front, ShotRole.REVERSE, back),
          "owner",
          NOW);

  @Test
  void picturesWithoutAPhotoAreSaidToBeMissing() {
    assertThat(shoot.shots()).hasSize(6);
    assertThat(shoot.shots())
        .filteredOn(shot -> shot.status() == ShotStatus.NOT_AVAILABLE)
        .extracting(Shot::role)
        .containsExactly(
            ShotRole.ALTERNATE, ShotRole.SIDE_PROFILE, ShotRole.DETAIL, ShotRole.PLAYING);
    Map<ShotRole, UUID> nothing = Map.of();
    UUID cymbal = UUID.randomUUID();
    assertThatThrownBy(() ->
            Photoshoot.plan(cymbal, ShootStyle.CLEAN_STUDIO, Stand.NONE, nothing, "owner", NOW))
        .isInstanceOf(RuleViolationException.class);
  }

  @Test
  void nothingIsShownBeforeTheOwnerHasApprovedAndPublishedIt() {
    List<Shot> wanted = start();
    assertThat(shoot.status()).isEqualTo(ShootStatus.GENERATING);
    assertThatThrownBy(() -> shoot.publish("owner", NOW)).isInstanceOf(ConflictException.class);

    shoot.finished(wanted.get(0).id(), MADE);
    assertThat(shoot.status()).isEqualTo(ShootStatus.GENERATING);
    shoot.finished(wanted.get(1).id(), MADE);
    assertThat(shoot.status()).isEqualTo(ShootStatus.REVIEW);
    assertThatThrownBy(() -> shoot.publish("owner", NOW))
        .isInstanceOf(RuleViolationException.class);

    shoot.approve(wanted.get(0).id(), "owner", NOW);
    assertThat(shoot.status()).isEqualTo(ShootStatus.PARTIALLY_APPROVED);
    assertThat(shoot.live()).isFalse();
    shoot.publish("owner", NOW);
    assertThat(shoot.status()).isEqualTo(ShootStatus.APPROVED);
    // The other one waits for a decision, so it stays hidden.
    assertThat(shoot.shots())
        .filteredOn(Shot::published)
        .extracting(Shot::id)
        .containsExactly(wanted.get(0).id());
  }

  @Test
  void anotherVersionKeepsTheOneThatIsShown() {
    UUID first = start().getFirst().id();
    shoot.shots().stream()
        .filter(shot -> shot.status() == ShotStatus.GENERATING)
        .forEach(shot -> shoot.finished(shot.id(), MADE));
    shoot.approve(first, "owner", NOW);
    shoot.publish("owner", NOW);

    Shot second = shoot.again(ShotRole.HERO, null, NOW);
    assertThat(second.number()).isEqualTo(2);
    assertThat(second.photoId()).isEqualTo(front);
    assertThat(shoot.shot(first).orElseThrow().published()).isTrue();
    assertThatThrownBy(() -> shoot.again(ShotRole.HERO, null, NOW))
        .isInstanceOf(ConflictException.class);

    shoot.finished(second.id(), MADE);
    shoot.approve(second.id(), "owner", NOW);
    assertThat(shoot.status()).isEqualTo(ShootStatus.PARTIALLY_APPROVED);
    assertThat(shoot.shot(first).orElseThrow().published()).as("until published").isTrue();
    shoot.publish("owner", NOW);
    assertThat(shoot.shot(first).orElseThrow())
        .returns(ShotStatus.SUPERSEDED, Shot::status)
        .returns(false, Shot::published)
        .returns(MADE, Shot::made);
    assertThat(shoot.shot(second.id()).orElseThrow().published()).isTrue();

    shoot.approve(first, "owner", NOW);
    shoot.publish("owner", NOW);
    assertThat(shoot.shot(first).orElseThrow().published()).as("back again").isTrue();
  }

  @Test
  void rejectingHidesAtOnce() {
    UUID first = start().getFirst().id();
    shoot.finished(first, MADE);
    shoot.shots().stream()
        .filter(shot -> shot.status() == ShotStatus.GENERATING)
        .forEach(shot -> shoot.failed(shot.id(), "Too small"));
    shoot.approve(first, "owner", NOW);
    shoot.publish("owner", NOW);
    shoot.reject(first, "owner", NOW);
    assertThat(shoot.live()).isFalse();
    assertThat(shoot.status()).isEqualTo(ShootStatus.REVIEW);
  }

  @Test
  void aRoomThatCannotBePaintedCanBeTriedAgain() {
    UUID room = UUID.randomUUID();
    shoot.start(room);
    shoot.fail("No credit");
    assertThat(shoot.status()).isEqualTo(ShootStatus.FAILED);
    shoot.start(room);
    assertThat(shoot.sceneReady()).hasSize(2);
    shoot.shots().stream()
        .filter(shot -> shot.status() == ShotStatus.GENERATING)
        .forEach(shot -> shoot.failed(shot.id(), "Too small"));
    assertThat(shoot.status()).isEqualTo(ShootStatus.FAILED);
  }

  @Test
  void cancelledMeansThatNothingComesAfterwards() {
    UUID first = start().getFirst().id();
    shoot.cancel();
    assertThat(shoot.status()).isEqualTo(ShootStatus.CANCELLED);
    assertThat(shoot.shot(first).orElseThrow().status()).isEqualTo(ShotStatus.FAILED);
    assertThatThrownBy(() -> shoot.again(ShotRole.HERO, null, NOW))
        .isInstanceOf(ConflictException.class);
  }

  @ParameterizedTest
  @CsvSource({
    "HI_HAT, HI_HAT",
    "RIDE, STRAIGHT",
    "CRASH, BOOM",
    "CHINA, BOOM",
    "SPLASH, BOOM",
    "GONG, NONE",
    "OTHER, NONE",
    "SOMETHING_NEW, NONE"
  })
  void theStandFollowsFromTheType(String type, Stand stand) {
    assertThat(Stand.usualFor(type)).isEqualTo(stand);
  }

  private List<Shot> start() {
    shoot.start(UUID.randomUUID());
    return shoot.sceneReady();
  }
}
