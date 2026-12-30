import {
  Component,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
  untracked,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { FromServerPipe, TranslatePipe } from '../../shared/i18n/i18n';
import { MediaItem } from '../media/media.api';
import {
  CONCERN_TEXTS,
  ComposeRequest,
  PROFILE_NAMES,
  Studio,
  StudioApi,
  StudioPhoto,
  StudioView,
  VIEW_NAMES,
} from './studio.api';

const POLL_MILLISECONDS = 3000;
/** The main photo of a new cymbal is started by itself, a moment after the page was opened. */
const POLLS_FOR_THE_FIRST = 20;
const LARGEST_BATCH = 20;
const NOT_ACCEPTED = ['ANALYZING', 'NEEDS_REVIEW', 'FAILED'];
const working = (photo: StudioPhoto) =>
  photo.status === 'ANALYZING' || photo.status === 'COMPOSING';

/** Chooses photos of one cymbal, has them cut out and lets the owner check every result. */
@Component({
  selector: 'cv-cymbal-studio',
  imports: [RouterLink, TranslatePipe, FromServerPipe],
  templateUrl: './cymbal-studio.html',
  styleUrl: './cymbal-studio.scss',
})
export class CymbalStudio {
  private readonly api = inject(StudioApi);

  readonly cymbalId = input.required<string>();
  /** Everything the cymbal has. Only finished pictures are offered. */
  readonly media = input.required<MediaItem[]>();
  readonly readOnly = input(false);
  /** Only hi-hats can be photographed as a pair. */
  readonly hiHat = input(false);

  /** A finished picture has joined those of the cymbal. */
  readonly approved = output<void>();
  /** Another photo can be used for a photoshoot, or one less. */
  readonly accepted = output<void>();

  protected readonly viewNames = VIEW_NAMES;
  protected readonly profileNames = PROFILE_NAMES;
  protected readonly concernTexts = CONCERN_TEXTS;
  protected readonly working = working;
  protected readonly studio = signal<Studio | null>(null);
  protected readonly picked = signal<ReadonlySet<string>>(new Set());
  protected readonly pair = signal(false);
  /** What the owner has chosen but not accepted yet. */
  protected readonly chosen = signal<Readonly<Record<string, StudioView>>>({});
  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);

  protected readonly offered = computed(() => {
    const taken = new Set(this.studio()?.photos.map((photo) => photo.sourceId));
    return this.media().filter(
      (item) =>
        (item.kind === 'PHOTO' || item.kind === 'INSPECTION') &&
        item.status === 'READY' &&
        !taken.has(item.id),
    );
  });
  protected readonly canStart = computed(
    () => this.picked().size > 0 && this.picked().size <= LARGEST_BATCH && !this.busy(),
  );
  private lastRefresh = 0;

  constructor() {
    // A removed photo takes its cut-out with it, so the list follows the photos.
    effect(() => {
      this.cymbalId();
      this.media();
      untracked(() => this.load());
    });
    // The main photo is accepted without a click, so every new state counts.
    let before: string | undefined;
    effect(() => {
      const now = this.studio()
        ?.photos.filter((photo) => !NOT_ACCEPTED.includes(photo.status))
        .map((photo) => photo.id + photo.view)
        .join();
      if (before !== undefined && now !== undefined && now !== before) {
        this.accepted.emit();
      }
      before = now ?? before;
    });
    effect((onCleanup) => {
      const studio = this.studio();
      const first = !studio?.photos.length && studio?.available && this.offered().length > 0;
      if (first || studio?.photos.some(working)) {
        let left = first ? POLLS_FOR_THE_FIRST : Infinity;
        const timer = setInterval(() => {
          if (left-- > 0) {
            void this.poll();
          }
        }, POLL_MILLISECONDS);
        onCleanup(() => clearInterval(timer));
      }
    });
  }

  protected toggle(id: string): void {
    const next = new Set(this.picked());
    if (!next.delete(id)) {
      next.add(id);
    }
    this.picked.set(next);
  }

  protected start(): Promise<void> {
    return this.run(async () => {
      await this.api.start(this.cymbalId(), [...this.picked()], this.hiHat() && this.pair());
      this.picked.set(new Set());
      this.pair.set(false);
    });
  }

  protected viewOf(photo: StudioPhoto): StudioView | null {
    return this.chosen()[photo.id] ?? photo.view;
  }

  protected choose(photo: StudioPhoto, view: string): void {
    this.chosen.update((all) => ({ ...all, [photo.id]: view as StudioView }));
  }

  /** An accepted photo offers this only after its view was changed. */
  protected canAccept(photo: StudioPhoto): boolean {
    const view = this.viewOf(photo);
    return !!view && (photo.status === 'NEEDS_REVIEW' || view !== photo.view);
  }

  protected accept(photo: StudioPhoto): Promise<void> {
    return this.run(() => this.api.accept(photo, this.viewOf(photo)!));
  }

  protected compose(photo: StudioPhoto, request: ComposeRequest = {}): Promise<void> {
    return this.run(() => this.api.compose(photo.id, request));
  }

  protected approve(photo: StudioPhoto): Promise<void> {
    return this.run(async () => {
      await this.api.approve(photo);
      this.approved.emit();
    });
  }

  /** The photo itself, to compare the finished picture with. */
  protected original(photo: StudioPhoto): string | null {
    return this.media().find((item) => item.id === photo.sourceId)?.links.detail ?? null;
  }

  protected reject(photo: StudioPhoto): Promise<void> {
    return this.run(() => this.api.reject(photo.id));
  }

  protected retry(photo: StudioPhoto): Promise<void> {
    return this.run(() => this.api.retry(photo.id));
  }

  protected percent(share: number): number {
    return Math.round(share * 1000) / 10;
  }

  /** Links expire, so a picture that fails to load gets a new one, but not again and again. */
  protected refreshLinks(): void {
    if (Date.now() - this.lastRefresh > 30_000) {
      this.lastRefresh = Date.now();
      void this.load();
    }
  }

  private async load(): Promise<void> {
    const cymbal = this.cymbalId();
    try {
      const fresh = await this.api.load(cymbal);
      if (cymbal === this.cymbalId()) {
        this.studio.set(fresh);
      }
    } catch (error) {
      this.error.set(describeError(error));
    }
  }

  /** New links would load every picture again, so only a new state counts. */
  private async poll(): Promise<void> {
    const cymbal = this.cymbalId();
    const states = (studio: Studio | null) =>
      studio?.photos.map((photo) => photo.id + photo.status).join();
    const fresh = await this.api.load(cymbal).catch(() => null);
    if (fresh && cymbal === this.cymbalId() && states(fresh) !== states(this.studio())) {
      this.studio.set(fresh);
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
