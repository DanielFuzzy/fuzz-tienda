package com.cymbalvault.sounds.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.cymbalvault.shared.domain.RuleViolationException;
import com.cymbalvault.sounds.domain.Mastering.Analysis;
import com.cymbalvault.sounds.domain.Mastering.Settings;
import java.util.Random;
import org.junit.jupiter.api.Test;

class MasteringTest {

  private static final int RATE = 48_000;
  private static final Settings USUAL = new Settings(0.05, 0.3, -1, 6);

  @Test
  void silenceGoesAndTheWholeDecayStays() {
    // Strikes after one second, fades by 10 dB in a second, and four seconds of room follow.
    Sound sound = strike(1, 6, 4, 0.5, 10, -80);
    Analysis found = Mastering.analyse(sound, USUAL);
    assertThat(found.from()).isCloseTo(0.95, within(0.03));
    // It reaches the noise of the room about 7 seconds after the strike.
    assertThat(found.to()).isBetween(6.3, 8.4);
    assertThat(found.flags()).isEmpty();
    assertThat(found.noiseDb()).isCloseTo(-80, within(3.0));
  }

  @Test
  void aDecayThatIsStillFadingIsNeverCut() {
    Sound cut = strike(0.5, 3, 0, 0.5, 10, -90);
    Analysis found = Mastering.analyse(cut, USUAL);
    assertThat(found.to()).isEqualTo(cut.seconds());
    assertThat(found.flags()).containsExactly(Flag.DECAY_CUT_OFF);
  }

  @Test
  void whatIsUnclearStaysAndIsSaid() {
    // Nothing before the strike to compare with, and only a short moment of quiet at the end.
    Sound sound = strike(0, 6, 0.5, 0.5, 12, -80);
    Analysis found = Mastering.analyse(sound, USUAL);
    assertThat(found.to()).isEqualTo(sound.seconds());
    assertThat(found.flags()).containsExactly(Flag.END_UNSURE);
  }

  /** As recorded at home: quiet, in a room that can be heard, with the click of the mouse. */
  @Test
  void aQuietStrikeIsFoundInTheNoiseOfARoom() {
    Sound sound = strike(1.5, 0.6, 1, 0.01, 12, -64);
    float[] wave = sound.channels()[0];
    for (int i = 0; i < RATE / 50; i++) {
      wave[RATE / 10 + i] += (float) (0.02 * Math.sin(0.4 * i));
      wave[wave.length - RATE / 5 + i] += (float) (0.02 * Math.sin(0.4 * i));
    }
    Analysis found = Mastering.analyse(sound, USUAL);
    assertThat(found.from()).isCloseTo(1.45, within(0.05));
    assertThat(found.to()).isBetween(2.2, 2.6);
    assertThat(found.flags()).contains(Flag.NOISY).doesNotContain(Flag.END_UNSURE);
  }

  @Test
  void severalStrikesStayTogether() {
    float[] all = new float[6 * RATE];
    for (double at : new double[] {1, 2, 3}) {
      float[] one = strike(at, 0.5, 5.5 - at, 0.3, 40, -75).channels()[0];
      for (int i = 0; i < all.length; i++) {
        all[i] += one[i];
      }
    }
    Analysis found = Mastering.analyse(new Sound(new float[][] {all}, RATE), USUAL);
    assertThat(found.from()).isCloseTo(0.95, within(0.03));
    assertThat(found.to()).isBetween(3.4, 4.1);
  }

  @Test
  void withoutAnyStrikeNothingIsCut() {
    Sound room = strike(0, 0, 3, 0, 0, -40);
    Analysis found = Mastering.analyse(room, USUAL);
    assertThat(found.from()).isZero();
    assertThat(found.to()).isEqualTo(room.seconds());
    assertThat(found.flags()).contains(Flag.END_UNSURE);
  }

  @Test
  void aSlowGongIsNotTakenForSilence() {
    Sound gong = strike(0.3, 20, 0, 0.5, 2.5, -90);
    Analysis found = Mastering.analyse(gong, USUAL);
    assertThat(found.to()).isEqualTo(gong.seconds());
    assertThat(found.flags()).contains(Flag.DECAY_CUT_OFF);
  }

  @Test
  void noiseAndCutOffPeaksAreNoticed() {
    assertThat(Mastering.analyse(strike(1, 4, 3, 0.1, 20, -45), USUAL).flags())
        .contains(Flag.NOISY);
    Sound loud = strike(0.5, 4, 3, 3, 15, -80);
    for (float[] channel : loud.channels()) {
      for (int i = 0; i < channel.length; i++) {
        channel[i] = Math.clamp(channel[i], -1, 1);
      }
    }
    assertThat(Mastering.analyse(loud, USUAL).flags()).contains(Flag.CLIPPED);
    Sound silent = new Sound(new float[1][RATE], RATE);
    assertThatThrownBy(() -> Mastering.analyse(silent, USUAL))
        .isInstanceOf(RuleViolationException.class);
  }

  @Test
  void volumeChangesEvenlyAndNeverTooMuch() {
    assertThat(Mastering.gain(-3, USUAL)).isEqualTo(2);
    assertThat(Mastering.gain(0.5, USUAL)).as("too loud").isEqualTo(-1.5);
    assertThat(Mastering.gain(-30, USUAL)).as("mostly noise").isEqualTo(6);
    assertThat(Mastering.stillQuiet(-30, 6, USUAL)).isTrue();
    assertThat(Mastering.stillQuiet(-10, 6, USUAL)).isFalse();

    Sound sound = strike(0, 1, 0, 0.25, 10, -90);
    Sound made = Mastering.render(sound, 0, 1, 6, 0);
    float factor = (float) Math.pow(10, 0.3);
    for (int i = 0; i < sound.length(); i += 97) {
      // Every sample by the same factor means that nothing was compressed, limited or filtered.
      assertThat(made.channels()[0][i]).isCloseTo(sound.channels()[0][i] * factor, within(1e-6f));
    }
    assertThat(sound.channels()[0][100])
        .isEqualTo(strike(0, 1, 0, 0.25, 10, -90).channels()[0][100]);
  }

  @Test
  void onlyCutsAreFaded() {
    float[] ones = new float[RATE];
    java.util.Arrays.fill(ones, 0.5f);
    Sound sound = new Sound(new float[][] {ones}, RATE);
    assertThat(Mastering.render(sound, 0, 1, 0, 0).channels()[0]).containsOnly(0.5f);
    float[] cut = Mastering.render(sound, 0.25, 0.75, 0, 0).channels()[0];
    assertThat(cut).hasSize(RATE / 2);
    assertThat(cut[0]).isZero();
    assertThat(cut[cut.length - 1]).isZero();
    assertThat(cut[RATE / 4]).isEqualTo(0.5f);
  }

  @Test
  void peaksBetweenTheSamplesCount() {
    // A quarter of the sampling rate, sampled beside its highest points.
    float[] wave = new float[4800];
    for (int i = 0; i < wave.length; i++) {
      wave[i] = (float) (0.5 * Math.sin(Math.PI / 2 * i + Math.PI / 4));
    }
    double peak = Mastering.truePeak(new Sound(new float[][] {wave}, RATE));
    // Its sudden start really swings a little higher.
    assertThat(peak).isCloseTo(20 * Math.log10(0.5), within(0.2));
  }

  @Test
  void theDrawingShowsTheLoudestOfEachPart() {
    float[] wave = new float[1000];
    wave[10] = -0.8f;
    wave[990] = 0.25f;
    assertThat(Mastering.peaks(new Sound(new float[][] {wave}, RATE), 10))
        .containsExactly(80, 0, 0, 0, 0, 0, 0, 0, 0, 25);
  }

  /**
   * @param fade in dB for each second
   * @param room level of the noise in dB
   */
  private static Sound strike(
      double lead, double ring, double quiet, double level, double fade, double room) {
    Random random = new Random(3);
    float[] wave = new float[(int) ((lead + ring + quiet) * RATE)];
    double noise = Math.pow(10, room / 20);
    for (int i = 0; i < wave.length; i++) {
      double t = (double) i / RATE - lead;
      double value = noise * random.nextGaussian();
      if (t >= 0 && t < ring) {
        value +=
            level * Math.pow(10, -fade * t / 20) * Math.sin(2 * Math.PI * 3010 * t + Math.PI / 2);
      }
      wave[i] = (float) value;
    }
    return new Sound(new float[][] {wave}, RATE);
  }
}
