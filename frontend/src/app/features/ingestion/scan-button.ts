import { Component, inject, input, signal } from '@angular/core';
import { Router } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { PICTURE_FILES } from '../media/media.api';
import { BatchApi } from './batch.api';
import { PendingScan } from './pending-scan';
import { TranslatePipe } from '../../shared/i18n/i18n';

/** The one way into the collection: photos of one cymbal or of many. The rest follows by itself. */
@Component({
  selector: 'cv-scan-button',
  imports: [TranslatePipe],
  template: `
    <label class="button primary" [class.busy]="busy() || disabled()">
      {{ busy() ? ('Opening…' | t) : ('Scan cymbals' | t) }}
      <input
        #photos
        type="file"
        multiple
        class="visually-hidden"
        [accept]="pictureFiles"
        [disabled]="busy() || disabled()"
        (change)="scan(photos)"
      />
    </label>
    @if (error(); as message) {
      <p class="notice error" role="alert">{{ message }}</p>
    }
  `,
  styles: `
    label {
      cursor: pointer;
    }
    label:focus-within {
      outline: 3px solid var(--bronze-bright);
      outline-offset: 2px;
    }
    .busy {
      opacity: 0.6;
      cursor: progress;
    }
    .notice {
      margin: 0.75rem 0 0;
    }
  `,
})
export class ScanButton {
  private readonly api = inject(BatchApi);
  private readonly pending = inject(PendingScan);
  private readonly router = inject(Router);

  /** What the owner says about all of the photos. */
  readonly note = input('');
  readonly disabled = input(false);

  protected readonly pictureFiles = PICTURE_FILES;
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected async scan(field: HTMLInputElement): Promise<void> {
    const photos = [...(field.files ?? [])];
    field.value = '';
    if (!photos.length) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      const scan = await this.api.start();
      if (this.note().trim()) {
        await this.api.describe(scan, this.note());
      }
      this.pending.put(scan, photos);
      await this.router.navigate(['/scan', scan]);
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
    }
  }
}
