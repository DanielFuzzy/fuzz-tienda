package com.cymbalvault.studio.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.studio.domain.Background.Settings;
import com.cymbalvault.studio.domain.Composition.Layout;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class BackgroundTest {

  private static final Set<Profile> SINGLE = Set.of(Profile.SINGLE_CYMBAL);
  private static final Set<StudioView> FRONT = Set.of(StudioView.FRONT);
  private static final BigDecimal REFERENCE = BigDecimal.valueOf(18);

  @Test
  void onlySwitchedOnBackgroundsForThisKindAndViewAreChosen() {
    Background right = scene(SINGLE, FRONT, true);
    List<Background> all =
        List.of(
            scene(SINGLE, FRONT, false),
            scene(SINGLE, Set.of(StudioView.ISOMETRIC, StudioView.BACK), true),
            scene(Set.of(Profile.HI_HAT_PAIR_OVERLAPPED), FRONT, true),
            right);
    for (long seed = 0; seed < 50; seed++) {
      assertThat(Background.choose(all, single(18), null, seed)).contains(right);
    }
    assertThat(Background.choose(all.subList(0, 3), single(18), null, 1)).isEmpty();
  }

  @Test
  void choiceVariesAvoidsTheLastOneAndCanBeRepeated() {
    List<Background> all =
        List.of(scene(SINGLE, FRONT, true), scene(SINGLE, FRONT, true), scene(SINGLE, FRONT, true));
    UUID last = all.getFirst().id();
    Set<UUID> seen = new HashSet<>();
    for (long seed = 0; seed < 100; seed++) {
      Background chosen = Background.choose(all, single(18), last, seed).orElseThrow();
      assertThat(Background.choose(all, single(18), last, seed)).contains(chosen);
      seen.add(chosen.id());
    }
    assertThat(seen).containsExactlyInAnyOrder(all.get(1).id(), all.get(2).id());
    assertThat(Background.choose(all.subList(0, 1), single(18), last, 1))
        .as("the only one is used again")
        .contains(all.getFirst());
  }

  @Test
  void closeUpsNeedNoView() {
    Background scene = scene(Set.of(Profile.DETAIL), Set.of(), true);
    Subject damage =
        new Subject(Profile.DETAIL, StudioView.DETAIL_DEFECT, BigDecimal.valueOf(20), 1, 1);
    assertThat(scene.holds(damage)).isTrue();
    assertThat(scene.layout(damage, 5)).isEqualTo(scene.layout(damage, 6));
    assertThat(scene.layout(damage, 5).cropSide()).as("no differences").isEqualTo(1);
  }

  @Test
  void sizeFollowsTheDiameter() {
    Background scene = with(0.6, REFERENCE, Variation.NONE);
    assertThat(scene.layout(single(18), 1).size()).isEqualTo(0.6, within(1e-9));
    assertThat(scene.layout(single(12), 1).size()).isEqualTo(0.4, within(1e-9));
    assertThat(scene.layout(single(20), 1).size()).isEqualTo(0.6 * 20 / 18, within(1e-9));
    assertThat(scene.trueToSize(single(20))).isTrue();
  }

  @Test
  void withoutAScaleOrADiameterTheUsualSizeIsTakenAndNamed() {
    Subject unknown = new Subject(Profile.SINGLE_CYMBAL, StudioView.FRONT, null, 1, 1);
    Background scaled = with(0.6, REFERENCE, Variation.NONE);
    assertThat(scaled.layout(unknown, 1).size()).isEqualTo(0.6);
    assertThat(scaled.trueToSize(unknown)).isFalse();
    Background unscaled = with(0.6, null, Variation.NONE);
    assertThat(unscaled.layout(single(12), 1).size()).isEqualTo(0.6);
    assertThat(unscaled.trueToSize(single(12))).isFalse();
  }

  @Test
  void whatIsTooLargeForTheSceneIsNotForcedIntoIt() {
    Background scene = with(0.86, REFERENCE, Variation.USUAL);
    assertThat(scene.holds(single(20))).isTrue();
    assertThat(scene.holds(single(22))).isFalse();
    Subject pair =
        new Subject(
            Profile.HI_HAT_PAIR_OVERLAPPED, StudioView.FRONT, BigDecimal.valueOf(14), 1.66, 1.05);
    Background forPairs =
        scene(Set.of(Profile.HI_HAT_PAIR_OVERLAPPED), FRONT, true); // 18 inches are 0.7 wide
    assertThat(forPairs.holds(pair)).isTrue();
    assertThat(
            forPairs.holds(
                new Subject(pair.profile(), pair.view(), BigDecimal.valueOf(16), 1.66, 1.05)))
        .isFalse();
  }

  @Test
  void differencesStayWithinTheLimitsAndCanBeRepeated() {
    Variation limits = new Variation(0.02, 0.01, 0.02, 0.05, 2);
    Background scene = with(0.6, REFERENCE, limits);
    Set<Layout> seen = new HashSet<>();
    for (long seed = 0; seed < 500; seed++) {
      Layout layout = scene.layout(single(18), seed);
      assertThat(scene.layout(single(18), seed)).isEqualTo(layout);
      seen.add(layout);
      double side = layout.cropSide();
      assertThat(side).isBetween(0.95, 1.0);
      assertThat(layout.cropLeft()).isBetween(0.0, 1 - side);
      assertThat(layout.cropTop()).isBetween(0.0, 1 - side);
      // Measured in the scene, not in the picture.
      assertThat(layout.x() * side + layout.cropLeft()).isCloseTo(0.45, within(0.02 + 1e-9));
      assertThat(layout.y() * side + layout.cropTop()).isCloseTo(0.45, within(0.01 + 1e-9));
      assertThat(layout.size() * side).isCloseTo(0.6, within(0.6 * 0.02 + 1e-9));
      assertThat(layout.rotation()).isBetween(-2.0, 2.0);
    }
    assertThat(seen).hasSize(500);
  }

  @Test
  void differencesNeverPushACymbalOutOfThePicture() {
    Background scene = with(0.86, REFERENCE, new Variation(0.05, 0.05, 0.02, 0.1, 3));
    for (long seed = 0; seed < 500; seed++) {
      Layout layout = scene.layout(single(18), seed);
      assertThat(layout.x() - layout.size() / 2).isGreaterThanOrEqualTo(-1e-6);
      assertThat(layout.x() + layout.size() / 2).isLessThanOrEqualTo(1 + 1e-6);
      assertThat(layout.y() + layout.size() / 2).isLessThanOrEqualTo(1 + 1e-6);
      double away = Math.hypot(1 - LogoPanel.WIDTH - layout.x(), 1 - LogoPanel.HEIGHT - layout.y());
      if (layout.cropSide() < 1) {
        assertThat(away).as("clear of the logo").isGreaterThan(layout.size() / 2);
      }
    }
  }

  @Test
  void settingsThatMakeNoSenseAreRefused() {
    assertThatThrownBy(() -> scene(Set.of(), FRONT, true))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> scene(SINGLE, Set.of(), true))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> new Variation(0, 0, 0.03, 0, 0))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> new Variation(0, 0, 0, 0, Double.NaN))
        .isInstanceOf(RuleViolationException.class);
    assertThatThrownBy(() -> with(0.6, BigDecimal.ZERO, Variation.NONE))
        .isInstanceOf(RuleViolationException.class);
  }

  private static Subject single(int inches) {
    return new Subject(Profile.SINGLE_CYMBAL, StudioView.FRONT, BigDecimal.valueOf(inches), 1, 1);
  }

  private static Background scene(Set<Profile> profiles, Set<StudioView> views, boolean enabled) {
    return background(
        new Settings(
            "Scene",
            profiles,
            views,
            new Placement(0.5, 0.45, 0.7),
            REFERENCE,
            Light.LEFT,
            Variation.USUAL,
            enabled));
  }

  private static Background with(double size, BigDecimal reference, Variation variation) {
    double centre = size > 0.8 ? 0.5 : 0.45;
    return background(
        new Settings(
            "Scene",
            SINGLE,
            FRONT,
            new Placement(centre, centre, size),
            reference,
            Light.LEFT,
            variation,
            true));
  }

  private static Background background(Settings settings) {
    return new Background(UUID.randomUUID(), UUID.randomUUID(), Instant.EPOCH, settings);
  }
}
