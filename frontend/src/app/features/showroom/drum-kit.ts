/**
 * Every sound of the shop, made from waves and noise. Nothing here was recorded or sampled, and the
 * beat was written for the shop, so nobody else has rights to it.
 */

/** Never the same twice sounds natural, always the same can be tested. */
function chances(seed: number): () => number {
  return () => {
    seed = (seed + 0x6d2b79f5) | 0;
    let mixed = Math.imul(seed ^ (seed >>> 15), seed | 1);
    mixed ^= mixed + Math.imul(mixed ^ (mixed >>> 7), mixed | 61);
    return ((mixed ^ (mixed >>> 14)) >>> 0) / 2 ** 32;
  };
}

const noises = new WeakMap<BaseAudioContext, AudioBuffer>();

function noiseOf(context: BaseAudioContext): AudioBuffer {
  let noise = noises.get(context);
  if (!noise) {
    noise = context.createBuffer(1, 2 * context.sampleRate, context.sampleRate);
    const chance = chances(7);
    noise.getChannelData(0).forEach((_, i, samples) => (samples[i] = 2 * chance() - 1));
    noises.set(context, noise);
  }
  return noise;
}

/** Rises at once, or within `attack`, and fades away. */
function envelope(
  to: AudioNode,
  at: number,
  level: number,
  decay: number,
  attack = 0.001,
): GainNode {
  const gain = to.context.createGain();
  gain.gain.setValueAtTime(0, at);
  gain.gain.linearRampToValueAtTime(level, at + attack);
  gain.gain.exponentialRampToValueAtTime(level / 1000, at + attack + decay);
  gain.gain.linearRampToValueAtTime(0, at + attack + decay + 0.01);
  gain.connect(to);
  return gain;
}

interface Tone {
  level: number;
  decay: number;
  attack?: number;
  /** Where the pitch goes, and how fast. */
  to?: number;
  within?: number;
  wave?: OscillatorType;
}

function tone(to: AudioNode, at: number, pitch: number, options: Tone): void {
  const { level, decay, attack = 0.001 } = options;
  const wave = to.context.createOscillator();
  wave.type = options.wave ?? 'sine';
  wave.frequency.setValueAtTime(pitch, at);
  if (options.to) {
    wave.frequency.exponentialRampToValueAtTime(options.to, at + (options.within ?? decay));
  }
  wave.connect(envelope(to, at, level, decay, attack));
  wave.start(at);
  wave.stop(at + attack + decay + 0.02);
}

interface Hiss {
  level: number;
  decay: number;
  attack?: number;
  filter: BiquadFilterType;
  pitch: number;
  to?: number;
  q?: number;
}

function hiss(to: AudioNode, at: number, options: Hiss): void {
  const { level, decay, attack = 0.001 } = options;
  const { context } = to;
  const noise = context.createBufferSource();
  noise.buffer = noiseOf(context);
  noise.loop = true;
  const filter = context.createBiquadFilter();
  filter.type = options.filter;
  filter.Q.value = options.q ?? 0.7;
  filter.frequency.setValueAtTime(options.pitch, at);
  if (options.to) {
    filter.frequency.exponentialRampToValueAtTime(options.to, at + attack + decay);
  }
  noise.connect(filter).connect(envelope(to, at, level, decay, attack));
  // Somewhere else in the noise each time, so that repeated strokes don't sound like a machine.
  noise.start(at, (at * 7.31) % 1.5);
  noise.stop(at + attack + decay + 0.02);
}

/** Many tones that don't belong together make it bronze. A large cymbal is lower and rings longer. */
function bronze(to: AudioNode, at: number, inches: number, level: number, decay: number): void {
  const chance = chances(Math.round(inches * 10));
  const lowest = 5600 / inches;
  for (let i = 0; i < 18; i++) {
    const pitch = lowest * (1 + i * 0.83 + chance() * 0.7);
    tone(to, at, pitch, {
      level: (level * (0.4 + 0.6 * chance())) / (4 + i * 0.35),
      // The high ones go first.
      decay: decay / (1 + i * 0.09),
      attack: 0.003 + 0.004 * chance(),
    });
  }
  hiss(to, at, { level: level * 0.35, decay: decay * 0.35, filter: 'highpass', pitch: 6500 });
}

const kick = (to: AudioNode, at: number, level: number) => {
  tone(to, at, 150, { to: 56, within: 0.07, level: level * 0.42, decay: 0.26 });
  // Small speakers play nothing that low. There, this is the drum.
  tone(to, at, 320, { to: 130, within: 0.05, level: level * 0.3, decay: 0.1, wave: 'triangle' });
  hiss(to, at, { level: level * 0.35, decay: 0.025, filter: 'lowpass', pitch: 3000 });
};

const snare = (to: AudioNode, at: number, level: number) => {
  tone(to, at, 215, { to: 178, level: level * 0.45, decay: 0.13, wave: 'triangle' });
  tone(to, at, 335, { level: level * 0.16, decay: 0.08 });
  hiss(to, at, { level: level * 0.85, decay: 0.19, filter: 'bandpass', pitch: 3200, q: 0.5 });
};

const tom = (to: AudioNode, at: number, level: number, pitch: number) => {
  tone(to, at, pitch * 1.5, { to: pitch, within: 0.06, level: level * 0.7, decay: 0.36 });
  hiss(to, at, { level: level * 0.1, decay: 0.04, filter: 'bandpass', pitch: 1200 });
};

const hat = (to: AudioNode, at: number, level: number, decay = 0.05) => {
  hiss(to, at, { level: level * 0.7, decay, filter: 'highpass', pitch: 6800 });
  bronze(to, at, 6, level * 0.2, decay * 1.4);
};

/** How each drum is struck once, and how long that is heard. */
const DRUMS = {
  kick: { stroke: kick, lasts: 0.4 },
  snare: { stroke: snare, lasts: 0.3 },
  hat: { stroke: hat, lasts: 0.15 },
  open: { stroke: (to, at, level) => hat(to, at, level, 0.35), lasts: 0.6 },
  ride: { stroke: (to, at, level) => bronze(to, at, 20, level * 0.45, 0.9), lasts: 1 },
  high: { stroke: (to, at, level) => tom(to, at, level, 165), lasts: 0.5 },
  middle: { stroke: (to, at, level) => tom(to, at, level, 125), lasts: 0.5 },
  low: { stroke: (to, at, level) => tom(to, at, level, 92), lasts: 0.5 },
} satisfies Record<
  string,
  { stroke: (to: AudioNode, at: number, level: number) => void; lasts: number }
>;
type Drum = keyof typeof DRUMS;

/** Every stroke would otherwise be made of dozens of waves, which takes a phone too long. */
async function strikeEach(sampleRate: number): Promise<Record<Drum, AudioBuffer>> {
  const struck = Object.entries(DRUMS).map(async ([name, { stroke, lasts }]) => {
    const context = new OfflineAudioContext(1, Math.ceil(lasts * sampleRate), sampleRate);
    stroke(context.destination, 0, 1);
    return [name, await context.startRendering()] as const;
  });
  return Object.fromEntries(await Promise.all(struck)) as Record<Drum, AudioBuffer>;
}

const BEATS_PER_MINUTE = 88;
const BARS = 8;
/** Sixteenth notes in a bar. */
const STEPS = 16;
const STEP = 60 / BEATS_PER_MINUTE / 4;
/** How late every second sixteenth note comes. */
const SWING = 0.16;
/** How long the last strokes ring into the beginning. */
const TAIL = 2;

/** Loudness from 1 to 9 for each sixteenth note. */
const PATTERNS = {
  kick: ['9.....4.7.6.....', '9.....4.7..5..3.'],
  snare: ['....8..1.1..8..1', '....8..1.1..8.1.'],
  hat: ['7.4.6.4.7.4.6.42', '7.4.6.4.7.426.4.'],
};

/** Eight bars of drums that go on without a seam. */
export async function renderBeat(sampleRate: number): Promise<AudioBuffer> {
  const struck = await strikeEach(sampleRate);
  const length = Math.round(BARS * STEPS * STEP * sampleRate);
  const context = new OfflineAudioContext(2, length + TAIL * sampleRate, sampleRate);
  const chance = chances(21);

  // A soft room around the drums, without sharp heights, so that one can talk over it.
  const mix = context.createBiquadFilter();
  mix.type = 'lowpass';
  mix.frequency.value = 9500;
  mix.connect(context.destination);
  const room = context.createConvolver();
  const echo = context.createBuffer(2, 0.7 * sampleRate, sampleRate);
  for (const channel of [0, 1]) {
    echo.getChannelData(channel).forEach((_, i, samples) => {
      samples[i] = (2 * chance() - 1) * Math.exp((-7 * i) / samples.length);
    });
  }
  room.buffer = echo;
  const distance = context.createGain();
  distance.gain.value = 0.16;
  room.connect(distance).connect(mix);
  const place = (pan: number) => {
    const at = context.createStereoPanner();
    at.pan.value = pan;
    at.connect(mix);
    at.connect(room);
    return at;
  };
  const drums = { kick: place(0), snare: place(0.05), hat: place(-0.3), ride: place(0.35) };
  const toms = [place(-0.2), place(0.05), place(0.3)];

  const strike = (drum: Drum, to: AudioNode, at: number, level: number) => {
    const source = context.createBufferSource();
    source.buffer = struck[drum];
    // Nobody hits the same spot twice.
    source.playbackRate.value = 0.98 + 0.04 * chance();
    const gain = context.createGain();
    gain.gain.value = level;
    source.connect(gain).connect(to);
    source.start(at);
  };

  for (let bar = 0; bar < BARS; bar++) {
    // The second half is played on the ride, and the last beat leads back to the beginning.
    const riding = bar >= BARS / 2;
    const last = bar === BARS - 1;
    const timeOf = (step: number) =>
      Math.max(0, (bar * STEPS + step + (step % 2 ? SWING : 0)) * STEP + 0.006 * (chance() - 0.5));
    const stroke = (pattern: string[], step: number) =>
      (Number(pattern[bar % 2][step]) || 0) * (0.09 + 0.02 * chance());
    for (let step = 0; step < STEPS; step++) {
      const filling = last && step >= 12;
      const [low, middle, high] = [PATTERNS.kick, PATTERNS.snare, PATTERNS.hat].map((each) =>
        stroke(each, step),
      );
      if (low) {
        strike('kick', drums.kick, timeOf(step), low);
      }
      if (middle && !filling) {
        strike('snare', drums.snare, timeOf(step), middle);
      }
      if (high && !filling) {
        if (riding && step % 2 === 0) {
          strike('ride', drums.ride, timeOf(step), high);
        } else {
          strike('hat', drums.hat, timeOf(step), high * 0.6);
        }
      }
      if (bar === 3 && step === 14) {
        strike('open', drums.hat, timeOf(step), 0.5);
      }
      if (filling) {
        const at = step - 12;
        if (at === 0) {
          strike('snare', drums.snare, timeOf(step), 0.6);
        } else {
          strike((['high', 'middle', 'low'] as const)[at - 1], toms[at - 1], timeOf(step), 0.6);
        }
      }
    }
  }

  const rendered = await context.startRendering();
  const beat = new AudioBuffer({ length, numberOfChannels: 2, sampleRate });
  let loudest = 0;
  for (const channel of [0, 1]) {
    const played = rendered.getChannelData(channel);
    const samples = beat.getChannelData(channel);
    samples.set(played.subarray(0, length));
    // What still rings after the end rings over the beginning.
    played.subarray(length).forEach((each, i) => (samples[i] += each));
    samples.forEach((each) => (loudest = Math.max(loudest, Math.abs(each))));
  }
  for (const channel of [0, 1]) {
    beat.getChannelData(channel).forEach((each, i, samples) => (samples[i] = each / loudest));
  }
  return beat;
}

/** A catch of steel, with a spring behind it. */
function latch(to: AudioNode, at: number): void {
  hiss(to, at, { level: 0.5, decay: 0.03, filter: 'bandpass', pitch: 3400, q: 2 });
  tone(to, at, 2350, { level: 0.07, decay: 0.07 });
  tone(to, at, 3730, { level: 0.05, decay: 0.05 });
  hiss(to, at + 0.045, { level: 0.35, decay: 0.04, filter: 'bandpass', pitch: 1500, q: 1.5 });
}

/** Wood and padding. */
function thud(to: AudioNode, at: number, level: number): void {
  tone(to, at, 130, { to: 70, within: 0.08, level: level * 0.55, decay: 0.2 });
  tone(to, at, 390, { to: 210, within: 0.05, level: level * 0.45, decay: 0.09, wave: 'triangle' });
  hiss(to, at, { level: level * 0.6, decay: 0.09, filter: 'lowpass', pitch: 1500, to: 350 });
}

/** The times are those of the lid that moves on the screen. */
export function openLid(to: AudioNode, at: number, still: boolean): void {
  latch(to, at);
  latch(to, at + 0.09);
  if (!still) {
    hiss(to, at + 0.25, {
      level: 0.16,
      attack: 0.4,
      decay: 0.5,
      filter: 'bandpass',
      pitch: 350,
      to: 900,
    });
  }
  thud(to, at + (still ? 0.15 : 1.15), 0.35);
}

export function closeLid(to: AudioNode, at: number, still: boolean): void {
  if (!still) {
    hiss(to, at, { level: 0.14, attack: 0.4, decay: 0.3, filter: 'bandpass', pitch: 800, to: 300 });
  }
  const shut = at + (still ? 0 : 0.66);
  thud(to, shut, 0.8);
  latch(to, shut + 0.14);
  latch(to, shut + 0.22);
}

/** It slides out of the padding, and rings a little. */
export function pickUp(to: AudioNode, at: number, inches: number): void {
  hiss(to, at, {
    level: 0.12,
    attack: 0.07,
    decay: 0.12,
    filter: 'bandpass',
    pitch: 1400,
    to: 4200,
  });
  bronze(to, at + 0.07, inches, 0.32, 0.055 * inches);
}

/** Bronze that the padding silences at once. */
export function putBack(to: AudioNode, at: number, inches: number): void {
  bronze(to, at, inches, 0.22, 0.16);
  thud(to, at + 0.03, 0.4);
}
