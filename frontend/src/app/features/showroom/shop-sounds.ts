import { DestroyRef, Injectable, signal } from '@angular/core';
import { closeLid, openLid, pickUp, putBack, renderBeat } from './drum-kit';

const STORED_AS = 'fuzz-showroom.sound';
/** Behind everything else. */
const BEAT = 0.28;
const EFFECTS = 0.6;
/** The beat waits for the lid, comes slowly, and goes faster. In seconds. */
const WAIT = 1.2;
const FADE_IN = 2;
const FADE_OUT = 0.5;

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
  private beat: Promise<AudioBuffer> | null = null;
  private playing: { source: AudioBufferSourceNode; gain: GainNode } | null = null;
  /** Whether the case is open, in the shop. */
  private wantsBeat = false;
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

  lidUp(): void {
    this.make((to, at) => openLid(to, at, stillness()));
  }

  lidDown(): void {
    this.make((to, at) => closeLid(to, at, stillness()));
  }

  /** One cymbal at a time. Who takes another one puts the first one back. */
  hold(cymbal: { id: string; diameterInches: number } | null): void {
    const before = this.held;
    if (before?.id === cymbal?.id) {
      return;
    }
    this.held = cymbal && { id: cymbal.id, inches: cymbal.diameterInches };
    this.make((to, at) => {
      if (before) {
        putBack(to, at, before.inches);
      }
      if (cymbal) {
        pickUp(to, at + (before ? 0.09 : 0), cymbal.diameterInches);
      }
    });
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
    if (this.wantsBeat) {
      void this.start();
    }
  }

  private make(sound: (to: AudioNode, at: number) => void): void {
    const { context } = this;
    // What was missed must not all be heard at once later.
    if (
      !context ||
      !this.on() ||
      (context.state !== 'running' && !navigator.userActivation?.isActive)
    ) {
      return;
    }
    const gain = context.createGain();
    gain.gain.value = EFFECTS;
    gain.connect(context.destination);
    sound(gain, context.currentTime + 0.01);
  }

  private async start(): Promise<void> {
    const { context } = this;
    if (!context || !this.on() || this.playing) {
      return;
    }
    let buffer: AudioBuffer;
    try {
      buffer = await (this.beat ??= renderBeat(context.sampleRate));
    } catch {
      // The shop works without music.
      return;
    }
    // Meanwhile the case may be closed again, or somebody else was faster.
    if (!this.wantsBeat || !this.on() || this.playing) {
      return;
    }
    const source = context.createBufferSource();
    source.buffer = buffer;
    source.loop = true;
    const gain = context.createGain();
    const at = context.currentTime + WAIT;
    gain.gain.setValueAtTime(0, at);
    gain.gain.linearRampToValueAtTime(BEAT, at + FADE_IN);
    source.connect(gain).connect(context.destination);
    source.start(at);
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
