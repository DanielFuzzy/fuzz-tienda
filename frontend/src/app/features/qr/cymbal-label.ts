import { httpResource } from '@angular/common/http';
import { Component, computed, inject, input, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { options } from '../collection/collection.api';
import { PREVIOUS_LABEL, PreviousLabel, QrApi, QrLabel } from './qr.api';
import { QrScanner } from './qr-scanner';
import { TranslatePipe, t } from '../../shared/i18n/i18n';

type Step = 'idle' | 'replacing' | 'scanning';

/** The QR label of one cymbal: create, link, print, replace and unassign it. */
@Component({
  selector: 'cv-cymbal-label',
  imports: [TranslatePipe, QrScanner, ReactiveFormsModule, RouterLink],
  templateUrl: './cymbal-label.html',
  styleUrl: './cymbal-label.scss',
})
export class CymbalLabel {
  private readonly api = inject(QrApi);

  readonly cymbalId = input.required<string>();
  /** An archived cymbal keeps its label but cannot get another one. */
  readonly readOnly = input(false);

  protected readonly describeError = describeError;
  protected readonly fates = options(PREVIOUS_LABEL);
  protected readonly label = httpResource<QrLabel | null>(
    () => `/api/cymbals/${this.cymbalId()}/qr-label`,
  );
  protected readonly current = computed(() =>
    this.label.hasValue() ? (this.label.value() ?? null) : null,
  );

  protected readonly step = signal<Step>('idle');
  protected readonly fate = new FormControl<PreviousLabel>('RETIRE', { nonNullable: true });
  /** A scanned code that waits for confirmation. */
  protected readonly candidate = signal<{ payload: string; obstacle: string | null } | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);

  protected generate(): Promise<void> {
    return this.run(async () => {
      await this.api.generateFor(this.cymbalId(), this.previous());
      this.finish();
    });
  }

  protected scanned(payload: string): Promise<void> {
    return this.run(async () => {
      const known = await this.api.resolve(payload);
      this.candidate.set({ payload, obstacle: known && this.obstacle(known) });
      this.step.set(this.current() ? 'replacing' : 'idle');
    });
  }

  protected link(payload: string): Promise<void> {
    return this.run(async () => {
      await this.api.linkScanned(this.cymbalId(), payload, this.previous());
      this.finish();
    });
  }

  protected unassign(label: QrLabel): Promise<void> {
    return this.run(async () => {
      await this.api.act(label.id, 'unassign');
      this.finish();
    });
  }

  protected cancel(): void {
    this.step.set('idle');
    this.candidate.set(null);
    this.error.set(null);
  }

  private previous(): PreviousLabel | null {
    return this.current() ? this.fate.value : null;
  }

  private obstacle(label: QrLabel): string | null {
    switch (label.status) {
      case 'AVAILABLE':
        return null;
      case 'ASSIGNED':
        return label.cymbal?.id === this.cymbalId()
          ? t('This is already the label of this cymbal.')
          : t(
              'This code already identifies {0}.',
              label.cymbal?.displayName ?? t('another cymbal'),
            );
      case 'LOST':
        return t('This label is marked as lost. Mark it as found on the QR labels page first.');
      case 'RETIRED':
        return t('This label is retired and cannot be used again.');
    }
  }

  private finish(): void {
    this.cancel();
    this.label.reload();
  }

  private async run(action: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await action();
    } catch (error) {
      this.error.set(describeError(error));
      if (this.step() === 'scanning') {
        this.step.set(this.current() ? 'replacing' : 'idle');
      }
    } finally {
      this.busy.set(false);
    }
  }
}
