import { DestroyRef, Injectable, signal } from '@angular/core';

const STORED_AS = 'fuzz-showroom.sound';

/** Single hits of a real drum kit, mixed for the shop. See docs/sounds. */
const RECORDINGS = ['beat', 'lid', 'latch', 'pick-up', 'put-back'] as const;
type Recording = (typeof RECORDINGS)[number];

/** Behind everything else. */
const BEAT = 0.16;
const EFFECTS = 0.35;
/** Eight bars. The recording has a bit more on both sides, so that the seam is never heard. */
const BEAT_FROM = 0.125;
const BEAT_LASTS = 25.6;
/** Just before the first stroke. */
const BEAT_FIRST = 0.2;
/** A sound that loads for longer than this no longer fits what is on the screen. In seconds. */
const LATE = 0.4;
/** The crash that was recorded. Others sound higher or lower. */
const RECORDED_INCHES = 17;
/** The beat waits for the lid, comes slowly, and goes faster. In seconds. */
const WAIT = 1.2;
const FADE_IN = 4;
const FADE_OUT = 1;

function wanted(): boolean {
  try {
    return localStorage.getItem(STORED_AS) !== 'off';
  } catch {
    return true;
  }
}

/**
 * What visitors hear. Browsers only allow it after a click or a key, so whatever comes before that is
 * skipped. The switch in the header turns everything off, and that is remembered on this device.
 */
@Injectable({ providedIn: 'root' })
export class ShopSounds {
  private readonly chosen = signal(wanted());
  readonly on = this.chosen.asReadonly();

  private context: AudioContext | null = null;
  private readonly recordings = new Map<Recording, Promise<AudioBuffer | null>>();
  private playing: { source: AudioBufferSourceNode; gain: GainNode } | null = null;
  /** Whether the case is open, in the shop. */
  private wantsBeat = false;
  /** Whether a real recording is being listened to. */
  private hushed = false;
  private held: { id: string; inches: number } | null = null;

  /** Belongs to the frame of the public pages. It is silent anywhere else. */
  visit(leaving: DestroyRef): void {
    const wake = () => this.wake();
    const hide = () => {
      if (document.hidden) {
        void this.context?.suspend();
      } else if (this.context) {
        this.wake();
      }
    };
    document.addEventListener('click', wake, true);
    document.addEventListener('keydown', wake, true);
    document.addEventListener('visibilitychange', hide);
    leaving.onDestroy(() => {
      document.removeEventListener('click', wake, true);
      document.removeEventListener('keydown', wake, true);
      document.removeEventListener('visibilitychange', hide);
      this.held = null;
      this.play(false);
    });
  }

  turn(on: boolean): void {
    this.chosen.set(on);
    try {
      localStorage.setItem(STORED_AS, on ? 'on' : 'off');
    } catch {
      // It then lasts until the page is closed.
    }
    if (on) {
      this.wake();
    } else {
      this.stop();
    }
  }

  /** The beat plays while the case is open. */
  play(open: boolean): void {
    this.wantsBeat = open;
    if (open) {
      void this.start();
    } else {
      this.stop();
    }
  }

  /** Nothing plays under the recording of a cymbal. */
  hush(quiet: boolean): void {
    this.hushed = quiet;
    if (quiet) {
      this.stop();
    } else if (this.wantsBeat) {
      void this.start();
    }
  }

  /** The times are those of the lid that moves on the screen. */
  lidUp(): void {
    this.make('latch', 0.7);
    this.make('lid', 0.35, stillness() ? 0.15 : 1.15);
  }

  lidDown(): void {
    const shut = stillness() ? 0 : 0.66;
    this.make('lid', 1, shut);
    this.make('latch', 0.7, shut + 0.14);
  }

  /** One cymbal at a time. Who takes another one puts the first one back. */
  hold(cymbal: { id: string; diameterInches: number } | null): void {
    const before = this.held;
    if (before?.id === cymbal?.id) {
      return;
    }
    this.held = cymbal && { id: cymbal.id, inches: cymbal.diameterInches };
    if (before) {
      this.make('put-back', 0.6, 0, before.inches);
    }
    if (cymbal) {
      this.make('pick-up', 0.6, before ? 0.09 : 0, cymbal.diameterInches);
    }
  }

  /** Has to happen within the click, or the browser stays silent. */
  private wake(): void {
    if (!this.on() || typeof AudioContext === 'undefined') {
      return;
    }
    this.context ??= new AudioContext();
    if (this.context.state !== 'running') {
      this.context.resume().catch(() => undefined);
    }
    RECORDINGS.filter((each) => each !== 'beat').forEach((each) => this.recording(each));
    if (this.wantsBeat) {
      void this.start();
    }
  }

  /** Null where it can't be had. The shop works without it. */
  private recording(name: Recording): Promise<AudioBuffer | null> {
    let loading = this.recordings.get(name);
    if (!loading) {
      loading = fetch(`/sounds/${name}.mp3`)
        .then((answer) => (answer.ok ? answer.arrayBuffer() : Promise.reject(answer.status)))
        .then((file) => this.context!.decodeAudioData(file))
        .catch(() => null);
      this.recordings.set(name, loading);
    }
    return loading;
  }

  private make(name: Recording, level: number, after = 0, inches = RECORDED_INCHES): void {
    const { context } = this;
    // What was missed must not all be heard at once later.
    if (
      !context ||
      !this.on() ||
      (context.state !== 'running' && !navigator.userActivation?.isActive)
    ) {
      return;
    }
    const at = context.currentTime + after;
    void this.recording(name).then((buffer) => {
      if (!buffer || !this.on() || context.currentTime > at + LATE) {
        return;
      }
      const source = context.createBufferSource();
      source.buffer = buffer;
      // Half of the way is enough to hear the difference, and stays natural.
      source.playbackRate.value = Math.sqrt(RECORDED_INCHES / inches);
      const gain = context.createGain();
      gain.gain.value = EFFECTS * level;
      source.connect(gain).connect(context.destination);
      source.start(Math.max(at, context.currentTime));
    });
  }

  private async start(): Promise<void> {
    const { context } = this;
    if (!context || !this.on() || this.hushed || this.playing) {
      return;
    }
    const buffer = await this.recording('beat');
    // Meanwhile the case may be closed again, or somebody else was faster.
    if (!buffer || !this.wantsBeat || !this.on() || this.hushed || this.playing) {
      return;
    }
    const source = context.createBufferSource();
    source.buffer = buffer;
    source.loop = true;
    source.loopStart = BEAT_FROM;
    source.loopEnd = BEAT_FROM + BEAT_LASTS;
    const gain = context.createGain();
    const at = context.currentTime + WAIT;
    gain.gain.setValueAtTime(0, at);
    gain.gain.linearRampToValueAtTime(BEAT, at + FADE_IN);
    source.connect(gain).connect(context.destination);
    source.start(at, BEAT_FIRST);
    this.playing = { source, gain };
  }

  private stop(): void {
    const { context, playing } = this;
    if (!context || !playing) {
      return;
    }
    this.playing = null;
    const now = context.currentTime;
    playing.gain.gain.cancelScheduledValues(now);
    playing.gain.gain.setTargetAtTime(0, now, FADE_OUT / 4);
    playing.source.stop(now + FADE_OUT);
  }
}

function stillness(): boolean {
  return matchMedia('(prefers-reduced-motion: reduce)').matches;
}
