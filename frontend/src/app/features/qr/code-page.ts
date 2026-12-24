import { httpResource } from '@angular/common/http';
import { Component, effect, inject, input } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { LABEL_STATUSES, QrLabel } from './qr.api';

/** Where a generated label leads when a phone camera opens it. */
@Component({
  selector: 'cv-code-page',
  imports: [RouterLink],
  template: `
    @if (label.error(); as error) {
      <h1>Label not recognised</h1>
      <p>{{ describeError(error) }}.</p>
      <a routerLink="/qr">Go to QR labels</a>
    } @else if (label.hasValue() && !label.value().cymbal) {
      <h1>This label has no cymbal</h1>
      <p>
        Its status is “{{ statuses[label.value().status] }}”. To link it, open a cymbal and choose
        “Use an existing QR”.
      </p>
      <a routerLink="/collection">Go to the collection</a>
    } @else {
      <p class="muted" role="status">Opening the cymbal…</p>
    }
  `,
})
export class CodePage {
  readonly code = input.required<string>();

  protected readonly statuses = LABEL_STATUSES;
  protected readonly describeError = describeError;
  protected readonly label = httpResource<QrLabel>(
    () => `/api/qr-codes/${encodeURIComponent(this.code())}`,
  );

  constructor() {
    const router = inject(Router);
    effect(() => {
      const cymbal = this.label.hasValue() ? this.label.value().cymbal : null;
      if (cymbal) {
        // Replaces this address, so that Back does not lead here again.
        void router.navigate(['/cymbals', cymbal.id], { replaceUrl: true });
      }
    });
  }
}
