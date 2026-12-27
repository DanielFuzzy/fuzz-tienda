import { httpResource } from '@angular/common/http';
import { Component, computed, inject, linkedSignal, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { describeError, problemCode } from '../../core/api/problem';
import { Page, options } from '../collection/collection.api';
import { CymbalPicker } from './cymbal-picker';
import { LABEL_STATUSES, LabelAction, LabelStatus, QrApi, QrLabel } from './qr.api';
import { QrLookup } from './qr-lookup';
import { TranslatePipe, t } from '../../shared/i18n/i18n';

const PAGE_SIZE = 50;
export const MAX_GENERATED = 60;

/** Every label the vault knows, with scanning, printing and lifecycle actions. */
@Component({
  selector: 'cv-qr-page',
  imports: [TranslatePipe, CymbalPicker, QrLookup, RouterLink],
  templateUrl: './qr-page.html',
  styleUrl: './qr-page.scss',
})
export class QrPage {
  private readonly api = inject(QrApi);
  private readonly router = inject(Router);

  protected readonly describeError = describeError;
  protected readonly statuses = options(LABEL_STATUSES);
  protected readonly statusNames = LABEL_STATUSES;
  protected readonly maxGenerated = MAX_GENERATED;

  protected readonly status = signal<LabelStatus | ''>('');
  protected readonly page = linkedSignal({ source: this.status, computation: () => 0 });
  protected readonly labels = httpResource<Page<QrLabel>>(() => ({
    url: '/api/qr-labels',
    params: {
      ...(this.status() ? { status: this.status() } : {}),
      page: this.page(),
      size: PAGE_SIZE,
    },
  }));
  protected readonly pageCount = computed(() =>
    this.labels.hasValue() ? Math.ceil(this.labels.value().total / PAGE_SIZE) : 0,
  );

  protected readonly panel = signal<'none' | 'scanning' | 'generating'>('none');
  protected readonly selected = signal<ReadonlySet<string>>(new Set());
  protected readonly assigning = signal<string | null>(null);
  protected readonly retiring = signal<string | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);

  protected setStatus(value: string): void {
    this.status.set(value as LabelStatus | '');
  }

  protected toggle(id: string): void {
    const next = new Set(this.selected());
    if (!next.delete(id)) {
      next.add(id);
    }
    this.selected.set(next);
  }

  protected generate(count: number): Promise<void> {
    return this.run(async () => {
      if (!Number.isInteger(count) || count < 1 || count > MAX_GENERATED) {
        this.error.set(t('Enter a number from 1 to {0}.', MAX_GENERATED));
        return;
      }
      const created = await this.api.generate(count);
      await this.router.navigate(['/qr/print'], {
        queryParams: { ids: created.map((label) => label.id).join(',') },
      });
    });
  }

  protected act(label: QrLabel, action: LabelAction): Promise<void> {
    return this.run(async () => {
      await this.api.act(label.id, action);
      this.retiring.set(null);
      this.labels.reload();
    });
  }

  protected assign(label: QrLabel, cymbalId: string): Promise<void> {
    return this.run(async () => {
      try {
        await this.api.assign(label.id, cymbalId);
        this.assigning.set(null);
        this.labels.reload();
      } catch (error) {
        if (problemCode(error) !== 'cymbal_has_label') {
          throw error;
        }
        this.error.set(t("That cymbal already has a label. Replace it from the cymbal's page."));
      }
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
