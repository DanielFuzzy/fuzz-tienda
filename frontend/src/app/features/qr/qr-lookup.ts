import { Component, computed, inject, output, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { describeError, problemCode } from '../../core/api/problem';
import { Phrase, TranslatePipe } from '../../shared/i18n/i18n';
import { CymbalSummary, options } from '../collection/collection.api';
import { CymbalPicker, nameOf } from './cymbal-picker';
import {
  LABEL_STATUSES,
  LabelStatus,
  PREVIOUS_LABEL,
  PreviousLabel,
  QrApi,
  QrLabel,
} from './qr.api';
import { QrScanner } from './qr-scanner';

const NO_CYMBAL: Record<LabelStatus | 'UNKNOWN', Phrase> = {
  UNKNOWN: 'The vault doesn’t know this code yet. Choose the cymbal that carries it.',
  AVAILABLE: 'This label is free. Choose the cymbal that carries it.',
  LOST: 'You marked this label as lost. Say that you found it, then choose its cymbal.',
  RETIRED: 'This label is retired and cannot be used again. Use another one.',
  ASSIGNED: "It doesn't identify a cymbal at the moment.",
};

/** Reads a label and opens the cymbal it belongs to, or lets the owner choose that cymbal. */
@Component({
  selector: 'cv-qr-lookup',
  imports: [CymbalPicker, QrScanner, ReactiveFormsModule, TranslatePipe],
  template: `
    @if (error(); as message) {
      <p class="notice error" role="alert">{{ message }}</p>
    }
    @if (found(); as result) {
      <h2>
        {{ result.label ? ('Label: {0}' | t: statusNames[result.label.status]) : ('New code' | t) }}
      </h2>
      <p class="payload">{{ result.payload }}</p>
      @if (cymbal(); as chosen) {
        <p>
          {{ 'Link it to this cymbal?' | t }} <strong>{{ nameOf(chosen) }}</strong>
        </p>
        @if (hasLabel()) {
          <div class="field">
            <label for="lookup-fate">{{
              'It already has a label. What happened to that one?' | t
            }}</label>
            <select id="lookup-fate" [formControl]="fate">
              @for (option of fates; track option.value) {
                <option [value]="option.value">{{ option.label }}</option>
              }
            </select>
          </div>
        }
        <div class="actions">
          <button
            type="button"
            class="button primary"
            [disabled]="busy()"
            (click)="link(result.payload, chosen)"
          >
            {{ 'Link and open it' | t }}
          </button>
          <button type="button" class="button" [disabled]="busy()" (click)="choose()">
            {{ 'Another cymbal' | t }}
          </button>
        </div>
      } @else if (choosing()) {
        <cv-cymbal-picker (picked)="cymbal.set($event)" (cancelled)="choosing.set(false)" />
      } @else {
        <p class="muted">{{ explanation() | t }}</p>
      }
    }
    @if (scanning()) {
      <cv-qr-scanner (scanned)="look($event)" (cancelled)="closed.emit()" />
    } @else if (!choosing()) {
      <div class="actions">
        @if (found(); as result) {
          @if (!result.label || result.label.status === 'AVAILABLE') {
            <button type="button" class="button primary" [disabled]="busy()" (click)="choose()">
              {{ 'Choose the cymbal' | t }}
            </button>
          }
          @if (!result.label) {
            <button
              type="button"
              class="button"
              [disabled]="busy()"
              (click)="register(result.payload)"
            >
              {{ 'Register as available' | t }}
            </button>
          }
          @if (result.label?.status === 'LOST') {
            <button
              type="button"
              class="button primary"
              [disabled]="busy()"
              (click)="markFound(result.label!)"
            >
              {{ 'Found it' | t }}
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
    .field {
      max-width: 26rem;
      margin: 0.75rem 0;
    }
  `,
})
export class QrLookup {
  readonly closed = output<void>();
  /** A label was added or changed, so lists of labels are outdated. */
  readonly registered = output<void>();

  private readonly api = inject(QrApi);
  private readonly router = inject(Router);

  protected readonly statusNames = LABEL_STATUSES;
  protected readonly nameOf = nameOf;
  protected readonly fates = options(PREVIOUS_LABEL);
  protected readonly scanning = signal(true);
  /** The last scanned code that does not lead to a cymbal. */
  protected readonly found = signal<{ payload: string; label: QrLabel | null } | null>(null);
  protected readonly explanation = computed(
    () => NO_CYMBAL[this.found()?.label?.status ?? 'UNKNOWN'],
  );
  protected readonly choosing = signal(false);
  /** Chosen, but only linked once the owner confirms it. */
  protected readonly cymbal = signal<CymbalSummary | null>(null);
  protected readonly hasLabel = signal(false);
  protected readonly fate = new FormControl<PreviousLabel>('RETIRE', { nonNullable: true });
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

  protected choose(): void {
    this.error.set(null);
    this.cymbal.set(null);
    this.hasLabel.set(false);
    this.choosing.set(true);
  }

  protected link(payload: string, cymbal: CymbalSummary): Promise<void> {
    return this.run(async () => {
      try {
        await this.api.linkScanned(cymbal.id, payload, this.hasLabel() ? this.fate.value : null);
      } catch (error) {
        if (problemCode(error) !== 'cymbal_has_label') {
          throw error;
        }
        this.hasLabel.set(true);
        return;
      }
      await this.router.navigate(['/cymbals', cymbal.id]);
    });
  }

  protected markFound(label: QrLabel): Promise<void> {
    return this.run(async () => {
      await this.api.act(label.id, 'found');
      this.found.set({ payload: label.payload, label: { ...label, status: 'AVAILABLE' } });
      this.registered.emit();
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
