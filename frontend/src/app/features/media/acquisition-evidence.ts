import { httpResource } from '@angular/common/http';
import { Component, inject, input, signal } from '@angular/core';
import { describeError } from '../../core/api/problem';
import { MediaApi, MediaItem, PICTURE_FILES } from './media.api';
import { UploadList } from './upload-list';
import { Upload, UploadQueue } from './upload-queue';
import { watchProcessing } from './watch-processing';
import { TranslatePipe } from '../../shared/i18n/i18n';

/** Receipts, invoices and screenshots that belong to one acquisition. */
@Component({
  selector: 'cv-acquisition-evidence',
  imports: [TranslatePipe, UploadList],
  template: `
    @if (!readOnly() || items().length) {
      <h4>{{ 'Receipts and screenshots' | t }}</h4>
    }
    @if (error() ?? (evidence.error() && describeError(evidence.error())); as message) {
      <p class="notice error" role="alert">{{ message }}</p>
    }
    @if (items().length) {
      <ul>
        @for (item of items(); track item.id) {
          <li>
            @if (item.links.thumbnail) {
              <img [src]="item.links.thumbnail" alt="" (error)="refreshLinks()" />
            }
            <span class="text">
              <a
                [href]="item.links.detail ?? item.links.original ?? item.links.download"
                target="_blank"
                rel="noopener"
                >{{ item.fileName }}</a
              >
              @if (item.status === 'PROCESSING') {
                <span class="muted" role="status">{{ 'Preparing the picture…' | t }}</span>
              }
              @if (item.status === 'FAILED') {
                <span class="muted">{{ 'No preview. The original is safe.' | t }}</span>
              }
            </span>
            @if (!readOnly()) {
              @if (removing() === item.id) {
                <button type="button" class="button danger" (click)="remove(item)">
                  {{ 'Remove file' | t }}
                </button>
                <button type="button" class="button" (click)="removing.set(null)">
                  {{ 'Keep' | t }}
                </button>
              } @else {
                <button
                  type="button"
                  class="text-button"
                  [attr.aria-label]="'Remove {0}' | t: item.fileName"
                  (click)="removing.set(item.id)"
                >
                  {{ 'Remove' | t }}
                </button>
              }
            }
          </li>
        }
      </ul>
    }
    @if (queue.uploads().length) {
      <cv-upload-list
        [uploads]="queue.uploads()"
        (again)="queue.again($event, send)"
        (dismissed)="queue.dismiss($event)"
      />
    }
    @if (!readOnly()) {
      <label class="button">
        {{ 'Add a receipt or screenshot' | t }}
        <input
          #files
          type="file"
          multiple
          class="visually-hidden"
          [accept]="accept"
          (change)="queue.add('EVIDENCE', files, send)"
        />
      </label>
    }
  `,
  styles: `
    :host {
      display: block;
    }
    h4 {
      margin: 0 0 0.5rem;
    }
    ul {
      margin: 0 0 0.75rem;
      padding: 0;
      list-style: none;
    }
    li {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 0.5rem 0.9rem;
      padding: 0.4rem 0;
    }
    img {
      width: 3rem;
      height: 3rem;
      border-radius: var(--radius);
      object-fit: cover;
    }
    .text {
      display: grid;
      flex: 1 1 8rem;
      min-width: 0;
      overflow-wrap: anywhere;
    }
    label {
      cursor: pointer;
    }
    label:focus-within {
      outline: 3px solid var(--bronze-bright);
      outline-offset: 2px;
    }
    cv-upload-list {
      display: block;
      margin-bottom: 0.75rem;
    }
  `,
})
export class AcquisitionEvidence {
  private readonly api = inject(MediaApi);

  readonly acquisitionId = input.required<string>();
  readonly readOnly = input(false);

  protected readonly describeError = describeError;
  protected readonly accept = `application/pdf,.pdf,${PICTURE_FILES}`;
  protected readonly evidence = httpResource<MediaItem[]>(
    () => `/api/acquisitions/${this.acquisitionId()}/evidence`,
  );
  protected readonly items = () => (this.evidence.hasValue() ? this.evidence.value() : []);
  protected readonly queue = new UploadQueue(() => this.evidence.reload());
  protected readonly removing = signal<string | null>(null);
  protected readonly error = signal<string | null>(null);
  private lastRefresh = 0;

  constructor() {
    watchProcessing(this.items, () => this.evidence.reload());
  }

  protected readonly send = (upload: Upload, progress: (percent: number) => void) =>
    this.api.uploadEvidence(this.acquisitionId(), upload.file, progress);

  /** Links expire, so a preview that fails to load gets one new set of links. */
  protected refreshLinks(): void {
    if (Date.now() - this.lastRefresh > 30_000) {
      this.lastRefresh = Date.now();
      this.evidence.reload();
    }
  }

  protected async remove(item: MediaItem): Promise<void> {
    this.error.set(null);
    this.removing.set(null);
    try {
      await this.api.remove(item.id);
    } catch (error) {
      this.error.set(describeError(error));
    }
    this.evidence.reload();
  }
}
