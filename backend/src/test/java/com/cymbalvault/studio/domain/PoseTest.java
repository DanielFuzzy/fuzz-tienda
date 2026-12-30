package com.cymbalvault.studio.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.cymbalvault.studio.domain.Pose.Fit;
import org.junit.jupiter.api.Test;

class PoseTest {

  @Test
  void theOutlineTellsFromHowHighAboveAPhotoWasTaken() {
    assertThat(pose(1, 90).elevation()).isEqualTo(90);
    assertThat(pose(0.5, 90).elevation()).isCloseTo(30, within(0.1));
    assertThat(pose(0.65, 90).fit()).isEqualTo(Fit.PLAYING);
    assertThat(pose(0.9, 90).fit()).isEqualTo(Fit.CLOSE);
    assertThat(pose(0.99, 90).fit()).isEqualTo(Fit.POOR);
    assertThat(pose(0.2, 90).fit()).isEqualTo(Fit.POOR);
    assertThat(pose(0.65, 270).fit()).as("facing the floor").isEqualTo(Fit.POOR);
  }

  @Test
  void aStandIsOnlyShownWhereItCouldHoldTheCymbal() {
    assertThat(pose(0.65, 100).holds(Stand.BOOM, false)).isTrue();
    assertThat(pose(0.65, 100).holds(Stand.NONE, false)).isFalse();
    assertThat(pose(0.8, 270).holds(Stand.STRAIGHT, true)).isFalse();
    assertThat(new Pose(0.65, 90, 0, 0, false).holds(Stand.BOOM, true)).isFalse();
    // Hi-hats lie flat. Seen from high above, only a plain backdrop can be behind them.
    assertThat(pose(0.6, 90).holds(Stand.HI_HAT, false)).isTrue();
    assertThat(pose(0.95, 90).holds(Stand.HI_HAT, false)).isFalse();
    assertThat(pose(0.95, 90).holds(Stand.HI_HAT, true)).isTrue();
  }

  @Test
  void aPlainRoomIsSuggestedWhereNothingElseWouldFit() {
    assertThat(suggested(0.65, Warmth.NEUTRAL, Stand.BOOM)).isEqualTo(ShootStyle.DARK_PREMIUM);
    assertThat(suggested(0.65, Warmth.WARM, Stand.BOOM)).isEqualTo(ShootStyle.VINTAGE_STUDIO);
    assertThat(suggested(0.65, Warmth.COOL, Stand.BOOM)).isEqualTo(ShootStyle.CLEAN_STUDIO);
    assertThat(suggested(0.99, Warmth.WARM, Stand.BOOM)).isEqualTo(ShootStyle.CLEAN_STUDIO);
    assertThat(suggested(0.9, Warmth.WARM, Stand.HI_HAT)).isEqualTo(ShootStyle.CLEAN_STUDIO);
    assertThat(ShootStyle.suggestedFor(null, Stand.BOOM)).isEqualTo(ShootStyle.CLEAN_STUDIO);
    assertThat(ShootStyle.VINTAGE_STUDIO.suits(Warmth.NEUTRAL)).isFalse();
  }

  private static ShootStyle suggested(double roundness, Warmth warmth, Stand stand) {
    return ShootStyle.suggestedFor(new Sight(pose(roundness, 90), Light.LEFT, warmth), stand);
  }

  private static Pose pose(double roundness, double towards) {
    return new Pose(roundness, towards, 0, 0, true);
  }
}
