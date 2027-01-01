import { httpResource } from '@angular/common/http';
import { Component, computed, inject, linkedSignal, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { protectUnsaved } from '../../shared/unsaved';
import { TranslatePipe } from '../../shared/i18n/i18n';
import { options } from '../collection/collection.api';
import { EXPORT_FIELDS, ExportField, REQUIRED_FIELDS, SalesApi, SellingSetup } from './sales.api';

const EMPTY: SellingSetup = {
  location: null,
  category: null,
  marginPercent: null,
  photoFolder: null,
  template: null,
};

/** What the vault has to know once to make files that ZapLister can import. */
@Component({
  selector: 'cv-sales-setup-page',
  imports: [RouterLink, TranslatePipe],
  templateUrl: './setup-page.html',
  styleUrl: './setup-page.scss',
})
export class SetupPage {
  private readonly api = inject(SalesApi);

  protected readonly describeError = describeError;
  protected readonly fields = options(EXPORT_FIELDS);
  protected readonly names = EXPORT_FIELDS;
  protected readonly saved = httpResource<SellingSetup>(() => '/api/sales/setup');
  protected readonly setup = linkedSignal<SellingSetup>(() => this.saved.value() ?? EMPTY);
  protected readonly missing = computed(() => {
    const filled = this.setup().template?.columns.map((column) => column.field) ?? [];
    return REQUIRED_FIELDS.filter((field) => !filled.includes(field));
  });
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly done = signal(false);

  constructor() {
    protectUnsaved(
      () => JSON.stringify(this.setup()) !== JSON.stringify(this.saved.value() ?? EMPTY),
    );
  }

  protected write(key: 'location' | 'category' | 'photoFolder', value: string): void {
    this.done.set(false);
    this.setup.update((setup) => ({ ...setup, [key]: value || null }));
  }

  protected writeMargin(value: string): void {
    this.done.set(false);
    this.setup.update((setup) => ({ ...setup, marginPercent: value === '' ? null : +value }));
  }

  /** The same content can't be in two columns, so it leaves the other one. */
  protected fill(index: number, value: string): void {
    const field = (value || null) as ExportField | null;
    this.done.set(false);
    this.setup.update((setup) => ({
      ...setup,
      template: {
        ...setup.template!,
        columns: setup.template!.columns.map((column, at) => ({
          ...column,
          field: at === index ? field : field && column.field === field ? null : column.field,
        })),
      },
    }));
  }

  protected async read(input: HTMLInputElement): Promise<void> {
    const file = input.files?.[0];
    input.value = '';
    if (file) {
      await this.run(async () => {
        const template = await this.api.readTemplate(file);
        this.setup.update((setup) => ({ ...setup, template }));
      });
    }
  }

  protected save(): Promise<void> {
    return this.run(async () => {
      const setup = this.setup();
      await this.api.saveSetup(setup);
      this.saved.set(setup);
      this.done.set(true);
    });
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    this.done.set(false);
    try {
      await action();
    } catch (error) {
      this.error.set(describeError(error));
    }
    this.busy.set(false);
  }
}
