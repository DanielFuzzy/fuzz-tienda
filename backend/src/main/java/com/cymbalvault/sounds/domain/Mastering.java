package com.cymbalvault.sounds.domain;

import com.cymbalvault.shared.domain.RuleViolationException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

/**
 * Cuts silence away and changes the volume of the whole, and nothing else. No equalizer, no
 * compressor, no limiter and no noise removal: a cymbal must sound like itself. How loud the room
 * is gets measured first, and what rises out of it is the cymbal. Where that leaves a doubt, more
 * of the recording stays.
 */
public final class Mastering {

  /** Raise it when the arithmetic changes. */
  public static final int PROCESS = 2;

  /**
   * @param leadSeconds what stays before the first sound
   * @param tailSeconds what stays after the last one
   * @param ceilingDb true peak that is never exceeded
   * @param mostGainDb the most that a quiet recording is raised
   */
  public record Settings(
      double leadSeconds, double tailSeconds, double ceilingDb, double mostGainDb) {

    public Settings {
      if (!(leadSeconds >= 0 && tailSeconds >= 0 && ceilingDb <= 0 && mostGainDb >= 0)) {
        throw new IllegalArgumentException("Impossible settings for sounds");
      }
    }

    @Override
    public String toString() {
      return "lead %ss, tail %ss, ceiling %s dBTP, most gain %s dB"
          .formatted(leadSeconds, tailSeconds, ceilingDb, mostGainDb);
    }
  }

  /**
   * @param from where the sound is suggested to start, in seconds
   * @param to the same for its end
   * @param truePeakDb of the whole
   * @param noiseDb level of the quiet parts, or null when there were none
   */
  public record Analysis(
      double from, double to, double truePeakDb, Double noiseDb, Set<Flag> flags) {}

  public static final double SILENCE = -120;

  private static final double WINDOW = 0.02;

  /** What is quieter than this before a loud strike is a hand on the stand, not the strike. */
  private static final double STRIKE = 35;

  /** By how much a strike is louder than the room, and by how much its last ringing. */
  private static final double RISES = 6;

  private static final double RINGS = 4;

  /** Another strike is about as loud as the main one and not much shorter. A click is neither. */
  private static final double AS_LOUD = 10;

  private static final double AS_LONG = 0.3;

  /** The end is sure when it is as quiet as before the strike, or stays even for this long. */
  private static final double EVEN = 3;

  private static final double EVEN_SECONDS = 1.5;

  /** Below this, nobody hears whether a cymbal has faded away. */
  private static final double INAUDIBLE = -75;

  private static final double QUIET = 6;
  private static final double LITTLE_NOISE = 40;
  private static final float FULL = 0.9989f;
  private static final int CLIPPED_SAMPLES = 3;
  private static final double FADE_IN = 0.003;
  private static final double FADE_OUT = 0.03;

  private static final int PHASES = 4;
  private static final int REACH = 12;
  private static final float[][] BETWEEN = between();

  private Mastering() {}

  public static Analysis analyse(Sound sound, Settings settings) {
    double truePeak = truePeak(sound);
    if (truePeak <= INAUDIBLE) {
      throw new RuleViolationException("sound_silent", "Nothing can be heard in this recording");
    }
    Set<Flag> flags = EnumSet.noneOf(Flag.class);
    if (clipped(sound)) {
      flags.add(Flag.CLIPPED);
    }
    double[] levels = levels(sound);
    double loudest = Arrays.stream(levels).max().orElse(SILENCE);
    double room = Math.max(INAUDIBLE, quietest(levels));
    List<Part> strikes = strikes(levels, room, loudest);
    if (strikes.isEmpty()) {
      // Nothing rises out of the room, so there is nothing to go by.
      flags.add(Flag.NOISY);
      flags.add(Flag.END_UNSURE);
      return new Analysis(0, sound.seconds(), truePeak, room, flags);
    }
    int first = strikes.getFirst().from();
    int end = strikes.getLast().to();
    while (end < levels.length && power(levels, end, end + span(0.2)) > room + RINGS) {
      end++;
    }

    double from = Math.max(0, first * WINDOW - settings.leadSeconds());
    double to = sound.seconds();
    Double before = first >= span(0.2) ? median(levels, 0, first) : null;
    double rest = median(levels, levels.length - span(0.3), levels.length);
    double quiet = (levels.length - end) * WINDOW;
    boolean sure =
        quiet >= EVEN_SECONDS && even(levels, end)
            || quiet > 0 && before != null && rest <= Math.max(INAUDIBLE, before) + EVEN;
    Double noise = before;
    if (sure) {
      to = Math.min(to, end * WINDOW + settings.tailSeconds());
      noise = median(levels, end, levels.length);
    } else {
      boolean ringing = before != null || rest > loudest - 2 * STRIKE;
      flags.add(ringing && rest > INAUDIBLE ? Flag.DECAY_CUT_OFF : Flag.END_UNSURE);
    }
    if (noise != null && loudest - noise < LITTLE_NOISE) {
      flags.add(Flag.NOISY);
    }
    return new Analysis(from, to, truePeak, noise, flags);
  }

  /** Windows from the first to before the last. */
  private record Part(int from, int to, double peak, double weight) {}

  /** Everything that rises out of the room, without clicks and what is much quieter. */
  private static List<Part> strikes(double[] levels, double room, double loudest) {
    double threshold = Math.max(room + RISES, loudest - STRIKE);
    List<Part> parts = new ArrayList<>();
    int from = -1;
    int last = -1;
    for (int i = 0; i <= levels.length; i++) {
      if (i < levels.length && levels[i] > threshold) {
        if (from < 0) {
          from = i;
        }
        last = i;
      } else if (from >= 0 && (i == levels.length || i - last > span(0.1))) {
        parts.add(part(levels, from, last + 1, room));
        from = -1;
      }
    }
    Part main = parts.stream().max(Comparator.comparingDouble(Part::weight)).orElse(null);
    return parts.stream()
        .filter(each -> each.peak() >= main.peak() - AS_LOUD)
        .filter(each -> each.weight() >= main.weight() * AS_LONG)
        .toList();
  }

  /** Loud and long weighs most, so that a click cannot be the main strike. */
  private static Part part(double[] levels, int from, int to, double room) {
    double[] part = Arrays.copyOfRange(levels, from, to);
    return new Part(
        from,
        to,
        Arrays.stream(part).max().orElse(SILENCE),
        Arrays.stream(part).map(level -> Math.max(0, level - room)).sum());
  }

  /** The level of the quietest moment that lasts. */
  private static double quietest(double[] levels) {
    int length = Math.min(levels.length, span(0.4));
    double least = 0;
    for (int i = 0; i + length <= levels.length; i += Math.max(1, length / 4)) {
      least = Math.min(least, median(levels, i, i + length));
    }
    return least;
  }

  /** A cymbal that still fades gets quieter, a room doesn't. */
  private static boolean even(double[] levels, int from) {
    int middle = (from + levels.length) / 2;
    return median(levels, from, middle) - median(levels, middle, levels.length) < EVEN / 2;
  }

  private static double power(double[] levels, int from, int to) {
    double sum = 0;
    int end = Math.min(to, levels.length);
    for (int i = from; i < end; i++) {
      sum += Math.pow(10, levels[i] / 10);
    }
    return 10 * Math.log10(Math.max(sum / (end - from), 1e-12));
  }

  /** The whole is raised or lowered by the same amount, so that nothing has to be limited. */
  public static double gain(double truePeakDb, Settings settings) {
    return Math.min(settings.ceilingDb() - truePeakDb, settings.mostGainDb());
  }

  public static boolean stillQuiet(double truePeakDb, double gainDb, Settings settings) {
    return truePeakDb + gainDb < settings.ceilingDb() - QUIET;
  }

  /**
   * @param fadeSeconds how long the end takes to fade away. A cut always takes a moment
   */
  public static Sound render(
      Sound sound, double from, double to, double gainDb, double fadeSeconds) {
    int start = Math.clamp(Math.round(from * sound.rate()), 0, sound.length());
    int end = Math.clamp(Math.round(to * sound.rate()), start, sound.length());
    float factor = (float) Math.pow(10, gainDb / 20);
    // Only so that a cut doesn't click.
    int in = start == 0 ? 0 : (int) (FADE_IN * sound.rate());
    int out = end == sound.length() ? 0 : (int) (Math.max(FADE_OUT, fadeSeconds) * sound.rate());
    float[][] result = new float[sound.channels().length][];
    for (int c = 0; c < result.length; c++) {
      float[] part = Arrays.copyOfRange(sound.channels()[c], start, end);
      for (int i = 0; i < part.length; i++) {
        float fade = 1;
        if (i < in) {
          fade = (float) i / in;
        }
        if (part.length - 1 - i < out) {
          fade = Math.min(fade, (float) (part.length - 1 - i) / out);
        }
        part[i] *= factor * fade;
      }
      result[c] = part;
    }
    return new Sound(result, sound.rate());
  }

  /** The loudest value of each part, from 0 to 100 where 100 is as loud as a file can be. */
  public static List<Integer> peaks(Sound sound, int parts) {
    int[] peaks = new int[parts];
    for (int p = 0; p < parts; p++) {
      int start = (int) ((long) sound.length() * p / parts);
      int end = (int) ((long) sound.length() * (p + 1) / parts);
      float most = 0;
      for (float[] channel : sound.channels()) {
        for (int i = start; i < end; i++) {
          most = Math.max(most, Math.abs(channel[i]));
        }
      }
      peaks[p] = Math.round(100 * Math.min(1, most));
    }
    return IntStream.of(peaks).boxed().toList();
  }

  /** Also finds what lies between the samples, as a loudspeaker would. In dBTP. */
  public static double truePeak(Sound sound) {
    float most = 0;
    for (float[] channel : sound.channels()) {
      for (int i = 0; i < channel.length; i++) {
        most = Math.max(most, Math.abs(channel[i]));
        // Between two quiet samples, there is nothing loud.
        float near = Math.max(Math.abs(channel[i]), Math.abs(channel[Math.max(0, i - 1)]));
        if (near < most * 0.4f) {
          continue;
        }
        for (float[] weights : BETWEEN) {
          float sum = 0;
          for (int k = 0; k < weights.length; k++) {
            int at = i - REACH + k;
            if (at >= 0 && at < channel.length) {
              sum += channel[at] * weights[k];
            }
          }
          most = Math.max(most, Math.abs(sum));
        }
      }
    }
    return decibels(most);
  }

  /** For each point between two samples, the weights of the samples around it. */
  private static float[][] between() {
    float[][] weights = new float[PHASES - 1][2 * REACH];
    for (int phase = 1; phase < PHASES; phase++) {
      double sum = 0;
      for (int k = 0; k < 2 * REACH; k++) {
        double distance = k - REACH + 1 - (double) phase / PHASES;
        double sinc = Math.sin(Math.PI * distance) / (Math.PI * distance);
        double window = Math.cos(Math.PI * distance / (2 * REACH));
        weights[phase - 1][k] = (float) (sinc * window * window);
        sum += weights[phase - 1][k];
      }
      for (int k = 0; k < 2 * REACH; k++) {
        weights[phase - 1][k] /= (float) sum;
      }
    }
    return weights;
  }

  private static boolean clipped(Sound sound) {
    for (float[] channel : sound.channels()) {
      int run = 0;
      for (int i = 0; i < channel.length; i++) {
        boolean same = i > 0 && Math.signum(channel[i]) == Math.signum(channel[i - 1]);
        run = Math.abs(channel[i]) < FULL ? 0 : same ? run + 1 : 1;
        if (run >= CLIPPED_SAMPLES) {
          return true;
        }
      }
    }
    return false;
  }

  /** Loudness of short windows, in dB. */
  private static double[] levels(Sound sound) {
    int size = Math.max(1, (int) (WINDOW * sound.rate()));
    double[] levels = new double[Math.max(1, sound.length() / size)];
    for (int w = 0; w < levels.length; w++) {
      double loudest = 0;
      for (float[] channel : sound.channels()) {
        double sum = 0;
        int end = Math.min(channel.length, (w + 1) * size);
        for (int i = w * size; i < end; i++) {
          sum += channel[i] * channel[i];
        }
        loudest = Math.max(loudest, sum / size);
      }
      levels[w] = decibels(Math.sqrt(loudest));
    }
    return levels;
  }

  private static int span(double seconds) {
    return (int) Math.round(seconds / WINDOW);
  }

  private static double median(double[] levels, int from, int to) {
    double[] part = Arrays.copyOfRange(levels, Math.max(0, from), Math.max(1, to));
    Arrays.sort(part);
    return part[part.length / 2];
  }

  private static double decibels(double value) {
    return Math.max(SILENCE, 20 * Math.log10(Math.max(value, 1e-9)));
  }
}
