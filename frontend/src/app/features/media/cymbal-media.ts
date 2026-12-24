import { DatePipe, DecimalPipe } from '@angular/common';
import { httpResource } from '@angular/common/http';
import {
  Component,
  ElementRef,
  computed,
  effect,
  inject,
  input,
  linkedSignal,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { describeError } from '../../core/api/problem';
import { MediaDetailsForm } from './media-details-form';
import { MediaApi, MediaDetails, MediaItem, MediaKind } from './media.api';

interface Upload {
  file: File;
  kind: MediaKind;
  percent: number;
  error: string | null;
}

const PICTURES = 'image/jpeg,image/png,image/webp,image/heic,image/heif,.heic,.heif';
const SOUNDS = 'audio/*,.wav,.flac,.aif,.aiff,.mp3,.m4a,.ogg,.opus';
const SECTIONS: { kind: MediaKind; title: string; add: string; empty: string; accept: string }[] = [
  {
    kind: 'PHOTO',
    title: 'Photos',
    add: 'Add photos',
    empty: 'No photos yet. The first one also represents the cymbal in your collection.',
    accept: PICTURES,
  },
  {
    kind: 'INSPECTION',
    title: 'Inspection photos',
    add: 'Add inspection photos',
    empty: 'Close-ups of the logo, keyhole, edge or damage go here.',
    accept: PICTURES,
  },
  {
    kind: 'RECORDING',
    title: 'Recordings',
    add: 'Add recordings',
    empty: 'No recordings yet.',
    accept: SOUNDS,
  },
];
const POLL_MILLISECONDS = 1500;

/** The photos and recordings of one cymbal: adding, viewing, describing and removing them. */
@Component({
  selector: 'cv-cymbal-media',
  imports: [DatePipe, DecimalPipe, MediaDetailsForm],
  templateUrl: './cymbal-media.html',
  styleUrl: './cymbal-media.scss',
})
export class CymbalMedia {
  private readonly api = inject(MediaApi);

  readonly cymbalId = input.required<string>();
  /** Nothing can be added to an archived cymbal. */
  readonly readOnly = input(false);
  /** The photo that represents the cymbal, or null. */
  readonly coverChanged = output<MediaItem | null>();

  protected readonly describeError = describeError;
  protected readonly sections = SECTIONS;
  protected readonly media = httpResource<MediaItem[]>(
    () => `/api/cymbals/${this.cymbalId()}/media`,
  );
  /** Keeps showing the last known list while a fresh one is loading. */
  protected readonly items = linkedSignal<MediaItem[] | undefined, MediaItem[]>({
    source: () => (this.media.hasValue() ? this.media.value() : undefined),
    computation: (fresh, previous) => fresh ?? previous?.value ?? [],
  });

  protected readonly uploads = signal<Upload[]>([]);
  protected readonly editing = signal<string | null>(null);
  protected readonly removing = signal<string | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);

  protected readonly openId = signal<string | null>(null);
  protected readonly open = computed(
    () => this.items().find((item) => item.id === this.openId()) ?? null,
  );
  /** The pictures one can leaf through, in the section of the open one. */
  private readonly neighbours = computed(() =>
    this.items().filter((item) => item.kind === this.open()?.kind && item.status === 'READY'),
  );
  protected readonly place = computed(() =>
    this.neighbours().findIndex((item) => item.id === this.openId()),
  );
  protected readonly count = computed(() => this.neighbours().length);

  private readonly viewer = viewChild<ElementRef<HTMLDialogElement>>('viewer');
  private lastRefresh = 0;

  constructor() {
    effect(() => {
      if (this.media.hasValue()) {
        this.coverChanged.emit(this.media.value().find((item) => item.cover) ?? null);
      }
    });
    // Asks only for the state, because every new list has new links and reloads all pictures.
    effect((onCleanup) => {
      const waiting = this.items().filter((item) => item.status === 'PROCESSING');
      if (!waiting.length) {
        return;
      }
      const timer = setInterval(async () => {
        const states = await Promise.all(
          waiting.map((item) => this.api.status(item.id).catch(() => null)),
        );
        if (states.some((state) => state && state.status !== 'PROCESSING')) {
          this.media.reload();
        }
      }, POLL_MILLISECONDS);
      onCleanup(() => clearInterval(timer));
    });
    effect(() => {
      const dialog = this.viewer()?.nativeElement;
      if (dialog && this.open() && !dialog.open) {
        dialog.showModal();
      } else if (dialog?.open && !this.open()) {
        dialog.close();
      }
    });
  }

  protected of(kind: MediaKind): MediaItem[] {
    return this.items().filter((item) => item.kind === kind);
  }

  protected uploadsOf(kind: MediaKind): Upload[] {
    return this.uploads().filter((upload) => upload.kind === kind);
  }

  protected add(kind: MediaKind, field: HTMLInputElement): void {
    const added = [...(field.files ?? [])].map((file) => ({ file, kind, percent: 0, error: null }));
    field.value = '';
    this.uploads.update((all) => [...all, ...added]);
    void this.uploadInTurn(added);
  }

  protected again(upload: Upload): void {
    this.patch(upload.file, { percent: 0, error: null });
    void this.uploadInTurn([upload]);
  }

  protected dismiss(upload: Upload): void {
    this.uploads.update((all) => all.filter((other) => other.file !== upload.file));
  }

  protected show(item: MediaItem): void {
    this.stopEditing();
    this.openId.set(item.id);
  }

  protected step(by: number): void {
    const next = this.neighbours()[this.place() + by];
    if (next && !this.editing()) {
      this.show(next);
    }
  }

  protected closeViewer(): void {
    this.stopEditing();
    this.openId.set(null);
  }

  /** Links expire, so a picture or sound that fails to load gets one new set of links. */
  protected refreshLinks(): void {
    if (Date.now() - this.lastRefresh > 30_000) {
      this.lastRefresh = Date.now();
      this.media.reload();
    }
  }

  protected save(item: MediaItem, details: MediaDetails): Promise<void> {
    return this.run(() => this.api.describe(item.id, item.version, details));
  }

  protected chooseAsCover(item: MediaItem): Promise<void> {
    return this.run(() => this.api.chooseAsCover(item.id));
  }

  protected retry(item: MediaItem): Promise<void> {
    return this.run(() => this.api.retry(item.id));
  }

  protected async remove(item: MediaItem): Promise<void> {
    await this.run(() => this.api.remove(item.id));
    if (!this.error()) {
      this.openId.set(null);
    }
  }

  protected edit(item: MediaItem): void {
    this.error.set(null);
    this.removing.set(null);
    this.editing.set(item.id);
  }

  protected stopEditing(): void {
    this.error.set(null);
    this.editing.set(null);
    this.removing.set(null);
  }

  /** One at a time, which is kinder to a phone connection than all at once. */
  private async uploadInTurn(uploads: Upload[]): Promise<void> {
    const cymbalId = this.cymbalId();
    for (const upload of uploads) {
      try {
        await this.api.upload(cymbalId, upload.kind, upload.file, (percent) =>
          this.patch(upload.file, { percent }),
        );
        this.dismiss(upload);
        this.media.reload();
      } catch (error) {
        this.patch(upload.file, { error: describeError(error) });
      }
    }
  }

  private patch(file: File, change: Partial<Upload>): void {
    this.uploads.update((all) =>
      all.map((upload) => (upload.file === file ? { ...upload, ...change } : upload)),
    );
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      await action();
      this.stopEditing();
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.media.reload();
      this.busy.set(false);
    }
  }
}
