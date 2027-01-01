import { httpResource } from '@angular/common/http';
import { Typed } from '../../shared/unsaved';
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
import { Messages } from '../../shared/messages';
import { Questions } from '../../shared/questions';
import { LocalNumberPipe, TranslatePipe, t } from '../../shared/i18n/i18n';

const NEW = 'new';

@Component({
  selector: 'cv-catalog-page',
  imports: [Typed, TranslatePipe, LocalNumberPipe, ModelEditor, ReactiveFormsModule],
  templateUrl: './catalog-page.html',
  styleUrl: './catalog-page.scss',
})
export class CatalogPage {
  private readonly api = inject(CollectionApi);
  private readonly questions = inject(Questions);
  private readonly messages = inject(Messages);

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
      this.messages.say(t('Saved.'));
    });
  }

  protected deleteManufacturer({ id, name }: Manufacturer): Promise<void> {
    return this.delete(name, () => this.api.deleteManufacturer(id));
  }

  protected deleteModel({ id, manufacturerName, productLine, name }: CymbalModel): Promise<void> {
    return this.delete(`${manufacturerName} ${productLine} ${name}`, () =>
      this.api.deleteModel(id),
    );
  }

  private async delete(name: string, action: () => Promise<unknown>): Promise<void> {
    const sure = await this.questions.ask({
      title: t('Delete {0}?', name),
      detail: t('This can’t be undone.'),
      yes: t('Delete'),
      no: t('Keep it'),
      danger: true,
    });
    if (sure) {
      await this.run(async () => {
        await action();
        this.messages.say(t('{0} is deleted.', name));
      });
    }
  }

  protected modelSaved(): void {
    this.editingModel.set(null);
    this.messages.say(t('Saved.'));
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
