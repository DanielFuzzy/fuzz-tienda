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
import { MediaApi, MediaDetails, MediaItem, MediaKind, PICTURE_FILES } from './media.api';
import { PhotoOrientationControl } from './photo-orientation';
import { UploadList } from './upload-list';
import { Upload, UploadQueue } from './upload-queue';
import { watchProcessing } from './watch-processing';
import { Questions } from '../../shared/questions';
import {
  FromServerPipe,
  LocalDatePipe,
  LocalNumberPipe,
  Phrase,
  TranslatePipe,
  text,
  t,
} from '../../shared/i18n/i18n';

const SOUNDS = 'audio/*,.wav,.flac,.aif,.aiff,.mp3,.m4a,.ogg,.opus,.webm';
const SECTIONS: {
  kind: MediaKind;
  title: Phrase;
  /** Null for pictures that the vault makes itself. */
  add: Phrase | null;
  empty: Phrase;
  accept: string;
}[] = [
  {
    kind: 'PHOTO',
    title: text('Photos'),
    add: text('Add photos'),
    empty: text('No photos yet. The first one also represents the cymbal in your collection.'),
    accept: PICTURE_FILES,
  },
  {
    kind: 'STUDIO',
    title: text('Studio pictures'),
    add: null,
    empty: text('Photos'),
    accept: '',
  },
  {
    kind: 'INSPECTION',
    title: text('Inspection photos'),
    add: text('Add inspection photos'),
    empty: text('Close-ups of the logo, keyhole, edge or damage go here.'),
    accept: PICTURE_FILES,
  },
  {
    kind: 'RECORDING',
    title: text('Recordings'),
    add: text('Add recordings'),
    empty: text('No recordings yet.'),
    accept: SOUNDS,
  },
];

/** The photos and recordings of one cymbal: adding, viewing, describing and removing them. */
@Component({
  selector: 'cv-cymbal-media',
  imports: [
    FromServerPipe,
    TranslatePipe,
    LocalDatePipe,
    LocalNumberPipe,
    MediaDetailsForm,
    PhotoOrientationControl,
    UploadList,
  ],
  templateUrl: './cymbal-media.html',
  styleUrl: './cymbal-media.scss',
})
export class CymbalMedia {
  private readonly api = inject(MediaApi);
  private readonly questions = inject(Questions);

  readonly cymbalId = input.required<string>();
  /** Nothing can be added to an archived cymbal. */
  readonly readOnly = input(false);
  /** The photo that represents the cymbal, or null. */
  readonly coverChanged = output<MediaItem | null>();

  /** Every file of the cymbal, whenever the list was loaded. */
  readonly loaded = output<MediaItem[]>();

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

  protected readonly queue = new UploadQueue(() => this.media.reload());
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
        this.loaded.emit(this.media.value());
        this.coverChanged.emit(this.media.value().find((item) => item.cover) ?? null);
      }
    });
    watchProcessing(this.items, () => this.media.reload());
    effect(() => {
      const dialog = this.viewer()?.nativeElement;
      if (dialog && this.open() && !dialog.open) {
        dialog.showModal();
      } else if (dialog?.open && !this.open()) {
        dialog.close();
      }
    });
  }

  reload(): void {
    this.media.reload();
  }

  protected of(kind: MediaKind): MediaItem[] {
    return this.items().filter((item) => item.kind === kind);
  }

  protected uploadsOf(kind: MediaKind): Upload[] {
    return this.queue.uploads().filter((upload) => upload.kind === kind);
  }

  protected readonly send = (upload: Upload, progress: (percent: number) => void) =>
    this.api.upload(this.cymbalId(), upload.kind, upload.file, progress);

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

  /** Without a picture to look at, so it asks with the name. */
  protected async removeBroken(item: MediaItem): Promise<void> {
    const sure = await this.questions.ask({
      title: t('Remove {0}?', item.fileName),
      yes: t('Remove'),
      no: t('Keep it'),
      danger: true,
    });
    if (sure) {
      await this.remove(item);
    }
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
