import { NgTemplateOutlet } from '@angular/common';
import { httpResource } from '@angular/common/http';
import {
  Component,
  computed,
  effect,
  inject,
  input,
  linkedSignal,
  output,
  signal,
  untracked,
} from '@angular/core';
import { describeError } from '../../core/api/problem';
import { FromServerPipe, TranslatePipe, t } from '../../shared/i18n/i18n';
import { Batch, BatchApi, PhotoGroup } from '../ingestion/batch.api';
import { CONFIDENCES } from '../ingestion/ingestion.api';
import { PendingScan } from '../ingestion/pending-scan';
import { MediaApi, MediaItem, PICTURE_FILES } from '../media/media.api';
import { UploadList } from '../media/upload-list';
import { Upload, UploadQueue } from '../media/upload-queue';
import { watchProcessing } from '../media/watch-processing';

/** Decides which photos show the same cymbal. The analyst may suggest it, the owner confirms it. */
@Component({
  selector: 'cv-photo-sorter',
  imports: [FromServerPipe, NgTemplateOutlet, TranslatePipe, UploadList],
  templateUrl: './photo-sorter.html',
  styleUrl: './photo-sorter.scss',
})
export class PhotoSorter {
  private readonly api = inject(BatchApi);
  private readonly mediaApi = inject(MediaApi);
  private readonly pending = inject(PendingScan);

  readonly batch = input.required<Batch>();
  /** The batch has to be read again. */
  readonly changed = output<void>();

  protected readonly describeError = describeError;
  protected readonly confidences = CONFIDENCES;
  protected readonly pictureFiles = PICTURE_FILES;

  /** Every answer about the batch brings new objects, and those must not load this again. */
  private readonly id = computed(() => this.batch().id);
  protected readonly files = httpResource<MediaItem[]>(() => `/api/ingestions/${this.id()}/files`);
  private readonly shown = linkedSignal<MediaItem[] | undefined, MediaItem[]>({
    source: () => (this.files.hasValue() ? this.files.value() : undefined),
    computation: (now, before) => now ?? before?.value ?? [],
  });
  protected readonly queue = new UploadQueue(() => this.files.reload());
  private readonly photos = computed(() => new Map(this.shown().map((each) => [each.id, each])));

  /** What the owner sees and changes. It follows the batch only when the analyst has answered. */
  private readonly arranged = linkedSignal<string, PhotoGroup[]>({
    source: () => `${this.batch().id} ${this.batch().status}`,
    computation: () => untracked(this.batch).groups,
  });
  protected readonly groups = computed(() =>
    this.arranged().map((each) => ({
      ...each,
      items: each.photos.flatMap((id) => this.photos().get(id) ?? []),
    })),
  );
  protected readonly filled = computed(() => this.groups().filter((each) => each.items.length));
  protected readonly unsorted = computed(() => {
    const sorted = new Set(this.arranged().flatMap((each) => each.photos));
    return this.shown().filter((each) => !sorted.has(each.id));
  });

  protected readonly emptySet: ReadonlySet<string> = new Set();
  protected readonly picked = signal<ReadonlySet<string>>(new Set());
  protected readonly grouping = computed(() => this.batch().status === 'GROUPING');
  protected readonly uploading = computed(() =>
    this.queue.uploads().some((upload) => !upload.error),
  );
  protected readonly preparing = computed(() =>
    this.shown().some((each) => each.status === 'PROCESSING'),
  );
  protected readonly scan = signal(true);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  private lastRefresh = 0;
  /** Changes are saved one after the other, so that the last one wins. */
  private saving: Promise<unknown> = Promise.resolve();

  /** Why the groups can't be confirmed yet, or null. */
  protected readonly obstacle = computed(() => {
    if (this.uploading()) {
      return t('Wait until your files have been uploaded.');
    }
    if (this.preparing()) {
      return t('The photos are still being prepared.');
    }
    const left = this.unsorted().length;
    return left ? t('Photos that belong to no cymbal yet: {0}.', left) : null;
  });

  constructor() {
    watchProcessing(this.shown, () => this.files.reload());
    effect(() => {
      const photos = this.pending.take(this.batch().id);
      if (photos.length) {
        untracked(() => this.queue.addFiles('PHOTO', photos, this.send));
      }
    });
  }
  protected readonly send = (upload: Upload, progress: (percent: number) => void) =>
    this.mediaApi.uploadToBatch(this.batch().id, upload.file, progress);

  protected toggle(id: string): void {
    this.picked.update((all) => {
      const next = new Set(all);
      if (!next.delete(id)) {
        next.add(id);
      }
      return next;
    });
  }

  /** Only when something is picked that isn't in the group already. */
  protected canTake(items: readonly MediaItem[]): boolean {
    return [...this.picked()].some((id) => !items.some((each) => each.id === id));
  }

  /** Moves what is picked to a group, or to none. */
  protected move(target: string | null): void {
    const moving = this.shown()
      .map((each) => each.id)
      .filter((id) => this.picked().has(id));
    this.arrange(
      this.arranged().map((each) => ({
        ...each,
        photos: [
          ...each.photos.filter((id) => !this.picked().has(id)),
          ...(each.id === target ? moving : []),
        ],
      })),
    );
  }

  protected newGroup(): void {
    const id = crypto.randomUUID();
    this.arranged.update((all) => [...all, { id, photos: [], confidence: null, evidence: null }]);
    this.move(id);
  }

  protected oneEach(): void {
    this.arrange([
      ...this.arranged(),
      ...this.unsorted().map((each) => ({
        id: crypto.randomUUID(),
        photos: [each.id],
        confidence: null,
        evidence: null,
      })),
    ]);
  }

  private arrange(groups: PhotoGroup[]): void {
    this.arranged.set(groups.filter((each) => each.photos.length));
    this.picked.set(new Set());
    const now = this.arranged();
    this.saving = this.saving
      .then(() => this.api.arrange(this.batch().id, now))
      .then(() => this.error.set(null))
      .catch((error) => this.error.set(describeError(error)));
  }

  protected removePicked(): Promise<void> {
    return this.run(async () => {
      const removed = [...this.picked()];
      await Promise.all(removed.map((id) => this.mediaApi.remove(id)));
      this.arrange(
        this.arranged().map((each) => ({
          ...each,
          photos: each.photos.filter((id) => !removed.includes(id)),
        })),
      );
      this.files.reload();
    });
  }

  protected suggest(): Promise<void> {
    return this.run(async () => {
      await this.saving;
      await this.api.suggestGroups(this.batch().id);
      this.picked.set(new Set());
      this.changed.emit();
    });
  }

  protected confirm(): Promise<void> {
    return this.run(async () => {
      await this.saving;
      const scan = this.scan() && this.batch().analyst.available;
      await this.api.confirmGroups(
        this.batch().id,
        this.filled().map(({ items, ...group }) => ({
          ...group,
          photos: items.map((each) => each.id),
        })),
        scan,
      );
      this.changed.emit();
    });
  }

  /** Links expire, so a picture that fails to load gets one new set of links. */
  protected refreshLinks(): void {
    if (Date.now() - this.lastRefresh > 30_000) {
      this.lastRefresh = Date.now();
      this.files.reload();
    }
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await action();
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
    }
  }
}
