import { HttpErrorResponse, httpResource } from '@angular/common/http';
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
import { TranslatePipe } from '../../shared/i18n/i18n';
import { Batch, BatchApi } from '../ingestion/batch.api';
import { PendingScan } from '../ingestion/pending-scan';
import { ScanNote } from '../ingestion/scan-note';
import { MediaApi, MediaItem, PICTURE_FILES } from '../media/media.api';
import { UploadList } from '../media/upload-list';
import { Upload, UploadQueue } from '../media/upload-queue';
import { watchProcessing } from '../media/watch-processing';

const AGAIN_MILLISECONDS = 1500;

/** Sends the photos up and starts the scan as soon as all of them are there. */
@Component({
  selector: 'cv-scan-intake',
  imports: [ScanNote, TranslatePipe, UploadList],
  template: `
    @if (error() ?? (files.error() && describeError(files.error())); as message) {
      <p class="notice error" role="alert">{{ message }}</p>
    }
    <section class="panel">
      <p class="state" role="status" [class.working]="working()">
        @if (grouping()) {
          {{ '{0} is finding out which cymbals these are…' | t: batch().analyst.name }}
        } @else if (uploading()) {
          {{ 'Photos still on their way: {0}' | t: uploading() }}
        } @else if (preparing()) {
          {{ 'The photos are being prepared…' | t }}
        } @else if (starting()) {
          {{ 'Starting the scan…' | t }}
        } @else if (usable()) {
          {{ 'Photos that are here: {0}' | t: usable() }}
        } @else {
          {{ 'There are no photos here yet.' | t }}
        }
      </p>
      <div class="photos">
        @for (photo of shown(); track photo.id) {
          @if (photo.links.thumbnail) {
            <img [src]="photo.links.thumbnail" [alt]="photo.fileName" />
          } @else {
            <span class="blank" [title]="photo.fileName"></span>
          }
        }
      </div>
      @for (photo of broken(); track photo.id) {
        <p class="problem">{{ "{0} can't be read and is left out." | t: photo.fileName }}</p>
      }
      @if (queue.uploads().length) {
        <cv-upload-list
          [uploads]="queue.uploads()"
          (again)="queue.again($event, send)"
          (dismissed)="queue.dismiss($event)"
        />
      }
      @if (!grouping() && !starting()) {
        <cv-scan-note
          class="note"
          [(note)]="note"
          [(busy)]="speaking"
          [listens]="batch().analyst.listens"
          (touched)="automatic.set(false)"
        />
      }
      @if (!working()) {
        <div class="actions">
          @if (usable()) {
            <button type="button" class="button primary" [disabled]="speaking()" (click)="scan()">
              {{ (batch().failure ? 'Try again' : 'Start the scan') | t }}
            </button>
          }
          <label class="button">
            {{ 'Add more photos' | t }}
            <input
              #more
              type="file"
              multiple
              class="visually-hidden"
              [accept]="pictureFiles"
              (change)="add(more)"
            />
          </label>
          @if (usable() && (batch().failure || error())) {
            <button
              type="button"
              class="text-button"
              [disabled]="speaking()"
              (click)="sortByHand()"
            >
              {{ 'Sort the photos by hand' | t }}
            </button>
          }
        </div>
      }
    </section>
  `,
  styles: `
    .state {
      margin: 0;
      font-size: 1.125rem;
    }
    .working::before {
      content: '';
      display: inline-block;
      width: 0.8em;
      height: 0.8em;
      margin-right: 0.6em;
      border: 2px solid var(--bronze-bright);
      border-right-color: transparent;
      border-radius: 50%;
      animation: turn 1s linear infinite;
    }
    @keyframes turn {
      to {
        transform: rotate(1turn);
      }
    }
    @media (prefers-reduced-motion: reduce) {
      .working::before {
        animation: none;
      }
    }
    .photos {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(5.5rem, 1fr));
      gap: 0.5rem;
      margin: 1rem 0;
    }
    img,
    .blank {
      display: block;
      width: 100%;
      aspect-ratio: 1;
      border-radius: var(--radius);
      background: var(--ground);
      object-fit: cover;
    }
    .note {
      margin: 1rem 0;
    }
    .problem {
      color: var(--danger);
    }
    label {
      cursor: pointer;
    }
    label:focus-within {
      outline: 3px solid var(--bronze-bright);
      outline-offset: 2px;
    }
  `,
})
export class ScanIntake {
  private readonly api = inject(BatchApi);
  private readonly mediaApi = inject(MediaApi);
  private readonly pending = inject(PendingScan);

  readonly batch = input.required<Batch>();
  /** The batch has to be read again. */
  readonly changed = output<void>();
  readonly byHand = output<void>();

  protected readonly describeError = describeError;
  protected readonly pictureFiles = PICTURE_FILES;
  /** Every answer about the batch brings new objects, and those must not load this again. */
  private readonly id = computed(() => this.batch().id);
  protected readonly files = httpResource<MediaItem[]>(() => `/api/ingestions/${this.id()}/files`);
  protected readonly shown = linkedSignal<MediaItem[] | undefined, MediaItem[]>({
    source: () => (this.files.hasValue() ? this.files.value() : undefined),
    computation: (now, before) => now ?? before?.value ?? [],
  });
  /** Nobody can look at anything before they are all there, so a few travel side by side. */
  protected readonly queue = new UploadQueue(() => this.files.reload(), 3);

  protected readonly grouping = computed(() => this.batch().status === 'GROUPING');
  protected readonly uploading = computed(
    () => this.queue.uploads().filter((each) => !each.error).length,
  );
  protected readonly preparing = computed(() =>
    this.shown().some((each) => each.status === 'PROCESSING'),
  );
  protected readonly usable = computed(
    () => this.shown().filter((each) => each.status === 'READY').length,
  );
  protected readonly broken = computed(() =>
    this.shown().filter((each) => each.status === 'FAILED'),
  );
  protected readonly starting = signal(false);
  protected readonly working = computed(
    () => this.grouping() || !!this.uploading() || this.preparing() || this.starting(),
  );
  protected readonly error = signal<string | null>(null);
  protected readonly note = linkedSignal({
    source: this.id,
    computation: () => untracked(() => this.batch().note ?? ''),
  });
  protected readonly speaking = signal(false);
  /**
   * Photos chosen here start the scan by themselves. After a reload nobody but the owner knows
   * whether some are missing. Nor do they start while the owner has something to say about them.
   */
  protected readonly automatic = signal(false);

  constructor() {
    watchProcessing(this.shown, () => this.files.reload());
    effect(() => {
      const photos = this.pending.take(this.batch().id);
      if (photos.length) {
        untracked(() => this.begin(photos));
      }
    });
    effect(() => {
      if (this.automatic() && !this.working() && !this.queue.uploads().length && this.usable()) {
        untracked(() => this.scan());
      }
    });
  }

  protected readonly send = (upload: Upload, progress: (percent: number) => void) =>
    this.mediaApi.uploadToBatch(this.batch().id, upload.file, progress);

  protected add(field: HTMLInputElement): void {
    const photos = [...(field.files ?? [])];
    field.value = '';
    if (photos.length) {
      this.begin(photos);
    }
  }

  private begin(photos: File[]): void {
    // Whoever has begun a note finishes it first.
    this.automatic.set(this.note() === (this.batch().note ?? '') && !this.speaking());
    this.queue.addFiles('PHOTO', photos, this.send);
  }

  protected async scan(): Promise<void> {
    this.automatic.set(false);
    this.starting.set(true);
    this.error.set(null);
    try {
      await this.saveNote();
      await this.startWhenPrepared();
      this.changed.emit();
    } catch (error) {
      this.error.set(describeError(error));
      this.starting.set(false);
    }
  }

  protected async sortByHand(): Promise<void> {
    try {
      await this.saveNote();
      this.byHand.emit();
    } catch (error) {
      this.error.set(describeError(error));
    }
  }

  private async saveNote(): Promise<void> {
    if (this.note().trim() !== (this.batch().note ?? '')) {
      await this.api.describe(this.batch().id, this.note());
    }
  }

  /** The vault knows best whether the last photo has been prepared. */
  private async startWhenPrepared(): Promise<void> {
    for (;;) {
      try {
        await this.api.scan(this.batch().id);
        return;
      } catch (error) {
        if (!(error instanceof HttpErrorResponse) || error.error?.code !== 'files_not_ready') {
          throw error;
        }
        await new Promise((resolve) => setTimeout(resolve, AGAIN_MILLISECONDS));
      }
    }
  }
}
