import { Component, inject, input, signal } from '@angular/core';
import { Router } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { PICTURE_FILES } from '../media/media.api';
import { IngestionApi } from './ingestion.api';
import { PendingScan } from './pending-scan';
import { TranslatePipe } from '../../shared/i18n/i18n';

/** Chooses or takes photos, and opens the registration that they fill in. */
@Component({
  selector: 'cv-scan-button',
  imports: [TranslatePipe],
  template: `
    <label class="button primary" [class.busy]="busy()">
      {{ busy() ? ('Opening…' | t) : ('Scan a cymbal' | t) }}
      <input
        #photos
        type="file"
        multiple
        class="visually-hidden"
        [accept]="pictureFiles"
        [disabled]="busy()"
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
  private readonly api = inject(IngestionApi);
  private readonly pending = inject(PendingScan);
  private readonly router = inject(Router);

  /** Called with the new draft before its page opens. */
  readonly prepare = input<(draft: string) => Promise<unknown>>(() => Promise.resolve());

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
      const draft = await this.api.start();
      await this.prepare()(draft);
      this.pending.put(draft, photos);
      await this.router.navigate(['/register', draft]);
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
    }
  }
}
