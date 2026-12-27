import { Component, computed, inject, input, output, signal } from '@angular/core';
import { describeError } from '../../core/api/problem';
import { TranslatePipe } from '../../shared/i18n/i18n';
import { BatchApi } from '../ingestion/batch.api';
import { MediaApi, MediaItem } from '../media/media.api';

/** Where photos can go: another cymbal of the same scan. */
export interface Target {
  id: string;
  label: string;
}

/** Corrects which cymbal a photo belongs to. */
@Component({
  selector: 'cv-photo-mover',
  imports: [TranslatePipe],
  template: `
    <p class="muted">{{ 'Tap the photos that belong somewhere else.' | t }}</p>
    <div class="photos">
      @for (photo of photos(); track photo.id) {
        <button
          type="button"
          [attr.aria-pressed]="picked().has(photo.id)"
          [attr.aria-label]="'Select {0}' | t: photo.fileName"
          [disabled]="busy()"
          (click)="toggle(photo.id)"
        >
          @if (photo.links.thumbnail) {
            <img [src]="photo.links.thumbnail" alt="" />
          }
        </button>
      }
    </div>
    @if (error(); as message) {
      <p class="notice error" role="alert">{{ message }}</p>
    }
    @if (chosen().length) {
      <div class="actions">
        <button type="button" class="button" [disabled]="busy()" (click)="move(null)">
          {{ 'They show a cymbal of its own' | t }}
        </button>
        @for (target of targets(); track target.id) {
          <button type="button" class="button" [disabled]="busy()" (click)="move(target.id)">
            {{ 'They show {0}' | t: target.label }}
          </button>
        }
        <button type="button" class="button danger" [disabled]="busy()" (click)="remove()">
          {{ 'Delete' | t }}
        </button>
      </div>
    }
  `,
  styles: `
    p {
      margin: 0 0 0.5rem;
    }
    .photos {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(5.5rem, 1fr));
      gap: 0.5rem;
      margin-bottom: 0.75rem;
    }
    .photos button {
      aspect-ratio: 1;
      padding: 0;
      overflow: hidden;
      border: 3px solid transparent;
      border-radius: var(--radius);
      background: var(--ground);
      cursor: pointer;
    }
    .photos [aria-pressed='true'] {
      border-color: var(--violet-bright);
      box-shadow: 0 0 0 2px var(--violet);
    }
    img {
      display: block;
      width: 100%;
      height: 100%;
      object-fit: cover;
    }
  `,
})
export class PhotoMover {
  private readonly api = inject(BatchApi);
  private readonly mediaApi = inject(MediaApi);

  readonly batch = input.required<string>();
  readonly photos = input.required<MediaItem[]>();
  readonly targets = input.required<Target[]>();
  readonly changed = output<void>();

  protected readonly picked = signal<ReadonlySet<string>>(new Set());
  protected readonly chosen = computed(() =>
    this.photos()
      .map((each) => each.id)
      .filter((id) => this.picked().has(id)),
  );
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected toggle(id: string): void {
    this.picked.update((all) => {
      const next = new Set(all);
      if (!next.delete(id)) {
        next.add(id);
      }
      return next;
    });
  }

  protected move(target: string | null): Promise<void> {
    return this.run(() => this.api.movePhotos(this.batch(), this.chosen(), target));
  }

  protected remove(): Promise<void> {
    return this.run(() => Promise.all(this.chosen().map((id) => this.mediaApi.remove(id))));
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await action();
      this.picked.set(new Set());
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
      this.changed.emit();
    }
  }
}
