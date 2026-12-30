import { Component, effect, inject, input, output, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { TranslatePipe } from '../../shared/i18n/i18n';
import { MediaItem } from '../media/media.api';
import { HitPoints } from './hit-points';
import { RecordingCard } from './recording-card';
import { SoundCapture } from './sound-capture';
import { soundName } from './sound-names';
import { READINESS, Recording, Said, SoundProfile, SoundsApi } from './sounds.api';

const POLL_MILLISECONDS = 2500;
const all = (profile: SoundProfile | null): Recording[] =>
  profile ? [...profile.slots.flatMap((slot) => slot.recordings), ...profile.others] : [];

/** The recordings of one cymbal: what its type needs, what is there, and what visitors hear. */
@Component({
  selector: 'cv-cymbal-sounds',
  imports: [HitPoints, RecordingCard, RouterLink, SoundCapture, TranslatePipe],
  templateUrl: './cymbal-sounds.html',
  styleUrl: './cymbal-sounds.scss',
})
export class CymbalSounds {
  private readonly api = inject(SoundsApi);

  readonly cymbalId = input.required<string>();
  /** Everything the cymbal has. A recording can also be added or removed there. */
  readonly media = input.required<MediaItem[]>();
  readonly readOnly = input(false);
  /** The files of the cymbal have changed. */
  readonly recorded = output<void>();

  protected readonly readiness = READINESS;
  protected readonly soundName = soundName;
  protected readonly profile = signal<SoundProfile | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);
  private lastRefresh = 0;

  constructor() {
    effect(() => {
      this.cymbalId();
      this.media();
      untracked(() => this.load());
    });
    effect((onCleanup) => {
      if (all(this.profile()).some((each) => ['QUEUED', 'PROCESSING'].includes(each.status))) {
        const timer = setInterval(() => void this.poll(), POLL_MILLISECONDS);
        onCleanup(() => clearInterval(timer));
      }
    });
  }

  protected sort(mediaId: string, categoryId: string): Promise<void> {
    return this.run(() =>
      this.api.add(this.cymbalId(), {
        mediaId,
        categoryId,
        captureMethod: 'UPLOAD',
        deviceLabel: null,
      }),
    );
  }

  protected approve(recording: Recording, takeId: string): Promise<void> {
    return this.run(() => this.api.approve(recording, takeId));
  }

  protected reject(recording: Recording): Promise<void> {
    return this.run(() => this.api.reject(recording));
  }

  protected again(recording: Recording, [from, to]: [number | null, number | null]): Promise<void> {
    return this.run(() => this.api.again(recording, from, to));
  }

  protected strike(points: { categoryId: string; x: number; y: number }[]): Promise<void> {
    return this.run(() => this.api.strike(this.cymbalId(), points));
  }

  protected describe(recording: Recording, categoryId: string, said: Said): Promise<void> {
    return this.run(() => this.api.describe(recording, categoryId, said));
  }

  /** Links expire. A player that fails gets a new one, but not again and again. */
  protected refreshLinks(): void {
    if (Date.now() - this.lastRefresh > 30_000) {
      this.lastRefresh = Date.now();
      void this.load();
    }
  }

  protected async load(): Promise<void> {
    const cymbal = this.cymbalId();
    try {
      const fresh = await this.api.profile(cymbal);
      if (cymbal === this.cymbalId()) {
        const first = !this.profile();
        this.profile.set(fresh);
        if (first && location.hash === '#sounds') {
          // The library leads here, but the page was still empty when it was opened.
          setTimeout(() => document.getElementById('sounds')?.scrollIntoView());
        }
      }
    } catch (error) {
      this.error.set(describeError(error));
    }
  }

  /** New links would stop what is being played, so only a new state counts. */
  private async poll(): Promise<void> {
    const cymbal = this.cymbalId();
    const states = (profile: SoundProfile | null) =>
      all(profile)
        .map((each) => each.id + each.version)
        .join();
    const fresh = await this.api.profile(cymbal).catch(() => null);
    if (fresh && cymbal === this.cymbalId() && states(fresh) !== states(this.profile())) {
      this.profile.set(fresh);
    }
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      await action();
    } catch (error) {
      this.error.set(describeError(error));
    }
    await this.load();
    this.busy.set(false);
  }
}
