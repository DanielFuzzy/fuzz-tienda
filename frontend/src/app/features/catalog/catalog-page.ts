import { httpResource } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { describeError } from '../../core/api/problem';
import {
  CYMBAL_TYPES,
  CollectionApi,
  CymbalModel,
  Manufacturer,
} from '../collection/collection.api';
import { ModelEditor } from '../collection/model-editor';
import { LocalNumberPipe, TranslatePipe, t } from '../../shared/i18n/i18n';

const NEW = 'new';

@Component({
  selector: 'cv-catalog-page',
  imports: [TranslatePipe, LocalNumberPipe, ModelEditor, ReactiveFormsModule],
  templateUrl: './catalog-page.html',
  styleUrl: './catalog-page.scss',
})
export class CatalogPage {
  private readonly api = inject(CollectionApi);

  protected readonly types = CYMBAL_TYPES;
  protected readonly describeError = describeError;
  protected readonly manufacturers = httpResource<Manufacturer[]>(() => '/api/manufacturers');
  protected readonly models = httpResource<CymbalModel[]>(() => '/api/cymbal-models');
  protected readonly loadError = computed(() => this.manufacturers.error() ?? this.models.error());

  /** The id being edited, "new" while adding, or null. */
  protected readonly editingManufacturer = signal<string | null>(null);
  protected readonly editingModel = signal<string | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);

  protected readonly manufacturerForm = new FormGroup({
    name: new FormControl('', { nonNullable: true, validators: Validators.required }),
    country: new FormControl('', { nonNullable: true }),
  });

  protected editManufacturer(manufacturer: Manufacturer | null): void {
    this.error.set(null);
    this.manufacturerForm.setValue({
      name: manufacturer?.name ?? '',
      country: manufacturer?.country ?? '',
    });
    this.editingManufacturer.set(manufacturer?.id ?? NEW);
  }

  protected async saveManufacturer(): Promise<void> {
    if (this.manufacturerForm.invalid) {
      this.error.set(t('Enter the name of the manufacturer.'));
      return;
    }
    const { name, country } = this.manufacturerForm.getRawValue();
    const input = { name, country: country || null };
    const id = this.editingManufacturer();
    await this.run(async () => {
      await (id === NEW
        ? this.api.createManufacturer(input)
        : this.api.updateManufacturer(id!, input));
      this.editingManufacturer.set(null);
    });
  }

  protected deleteManufacturer(id: string): Promise<void> {
    return this.run(() => this.api.deleteManufacturer(id));
  }

  protected deleteModel(id: string): Promise<void> {
    return this.run(() => this.api.deleteModel(id));
  }

  protected modelSaved(): void {
    this.editingModel.set(null);
    this.reload();
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await action();
      this.reload();
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
    }
  }

  private reload(): void {
    this.manufacturers.reload();
    this.models.reload();
  }
}
