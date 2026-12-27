import { Component, inject, output, signal } from '@angular/core';
import { Router } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { TranslatePipe } from '../../shared/i18n/i18n';
import { LABEL_STATUSES, QrApi, QrLabel } from './qr.api';
import { QrScanner } from './qr-scanner';

/** Reads a label and opens the cymbal it belongs to. */
@Component({
  selector: 'cv-qr-lookup',
  imports: [QrScanner, TranslatePipe],
  template: `
    @if (error(); as message) {
      <p class="notice error" role="alert">{{ message }}</p>
    }
    @if (found(); as result) {
      <h2>
        {{ result.label ? ('Label: {0}' | t: statusNames[result.label.status]) : ('New code' | t) }}
      </h2>
      <p class="payload">{{ result.payload }}</p>
      <p class="muted">
        {{
          (result.label
            ? "It doesn't identify a cymbal at the moment."
            : "The vault doesn't know this code. Register it now to link it later, or scan it from the page of a cymbal."
          ) | t
        }}
      </p>
    }
    @if (scanning()) {
      <cv-qr-scanner (scanned)="look($event)" (cancelled)="closed.emit()" />
    } @else {
      <div class="actions">
        @if (found(); as result) {
          @if (!result.label) {
            <button
              type="button"
              class="button primary"
              [disabled]="busy()"
              (click)="register(result.payload)"
            >
              {{ 'Register as available' | t }}
            </button>
          }
        }
        <button type="button" class="button" [disabled]="busy()" (click)="again()">
          {{ 'Scan another label' | t }}
        </button>
        <button type="button" class="button" (click)="closed.emit()">{{ 'Close' | t }}</button>
      </div>
    }
  `,
  styles: `
    .payload {
      overflow-wrap: anywhere;
    }
  `,
})
export class QrLookup {
  readonly closed = output<void>();
  readonly registered = output<void>();

  private readonly api = inject(QrApi);
  private readonly router = inject(Router);

  protected readonly statusNames = LABEL_STATUSES;
  protected readonly scanning = signal(true);
  /** The last scanned code that does not lead to a cymbal. */
  protected readonly found = signal<{ payload: string; label: QrLabel | null } | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected again(): void {
    this.found.set(null);
    this.error.set(null);
    this.scanning.set(true);
  }

  protected look(payload: string): Promise<void> {
    this.scanning.set(false);
    return this.run(async () => {
      const label = await this.api.resolve(payload);
      if (label?.cymbal) {
        await this.router.navigate(['/cymbals', label.cymbal.id]);
      } else {
        this.found.set({ payload, label });
      }
    });
  }

  protected register(payload: string): Promise<void> {
    return this.run(async () => {
      await this.api.registerPreprinted(payload);
      this.registered.emit();
      this.closed.emit();
    });
  }

  private async run(action: () => Promise<void>): Promise<void> {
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
