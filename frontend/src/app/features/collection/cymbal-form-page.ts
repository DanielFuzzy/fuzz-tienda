import { DecimalPipe } from '@angular/common';
import { httpResource } from '@angular/common/http';
import { Component, computed, effect, inject, input, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { AssessmentFields, assessmentGroup, assessmentInput } from './assessment-form';
import {
  CYMBAL_TYPES,
  CollectionApi,
  Cymbal,
  CymbalDetails,
  CymbalModel,
  Manufacturer,
} from './collection.api';
import { ModelEditor } from './model-editor';

/** Registers a cymbal, or edits one when the route carries an id. */
@Component({
  selector: 'cv-cymbal-form-page',
  imports: [AssessmentFields, DecimalPipe, ModelEditor, ReactiveFormsModule, RouterLink],
  templateUrl: './cymbal-form-page.html',
  styleUrl: './cymbal-form-page.scss',
})
export class CymbalFormPage {
  private readonly api = inject(CollectionApi);
  private readonly router = inject(Router);

  readonly id = input<string>();

  protected readonly types = CYMBAL_TYPES;
  protected readonly describeError = describeError;
  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly addingModel = signal(false);
  protected readonly assessing = signal(false);

  protected readonly models = httpResource<CymbalModel[]>(() => '/api/cymbal-models');
  protected readonly manufacturers = httpResource<Manufacturer[]>(() => '/api/manufacturers');
  protected readonly cymbal = httpResource<Cymbal>(() =>
    this.id() ? `/api/cymbals/${this.id()}` : undefined,
  );

  protected readonly loadError = computed(
    () => this.models.error() ?? this.manufacturers.error() ?? this.cymbal.error(),
  );
  protected readonly ready = computed(
    () =>
      this.models.hasValue() &&
      this.manufacturers.hasValue() &&
      (!this.id() || this.cymbal.hasValue()),
  );

  protected readonly assessment = assessmentGroup();
  protected readonly form = new FormGroup({
    modelId: new FormControl('', { nonNullable: true, validators: Validators.required }),
    nickname: new FormControl('', { nonNullable: true }),
    serialNumber: new FormControl('', { nonNullable: true }),
    weightGrams: new FormControl<number | null>(null, [
      Validators.min(1),
      Validators.max(100_000),
      Validators.pattern(/^\d+$/),
    ]),
    productionYear: new FormControl<number | null>(null, [
      Validators.min(1600),
      Validators.max(9999),
      Validators.pattern(/^\d+$/),
    ]),
    finish: new FormControl('', { nonNullable: true }),
    markings: new FormControl('', { nonNullable: true }),
    notes: new FormControl('', { nonNullable: true }),
  });

  constructor() {
    effect(() => {
      if (this.cymbal.hasValue()) {
        const cymbal = this.cymbal.value();
        this.form.setValue({
          modelId: cymbal.model.id,
          nickname: cymbal.nickname ?? '',
          serialNumber: cymbal.serialNumber ?? '',
          weightGrams: cymbal.weightGrams,
          productionYear: cymbal.productionYear,
          finish: cymbal.finish ?? '',
          markings: cymbal.markings ?? '',
          notes: cymbal.notes ?? '',
        });
      }
    });
  }

  protected modelSaved(id: string): void {
    this.models.reload();
    this.manufacturers.reload();
    this.form.controls.modelId.setValue(id);
    this.addingModel.set(false);
  }

  protected async save(): Promise<void> {
    this.form.markAllAsTouched();
    this.assessment.markAllAsTouched();
    if (this.form.controls.modelId.invalid) {
      this.error.set('Choose the model of this cymbal first.');
      return;
    }
    if (this.form.invalid || (this.assessing() && this.assessment.invalid)) {
      this.error.set('Check the highlighted fields.');
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      const id = this.id();
      const details = this.details();
      if (id) {
        await this.api.update(id, this.cymbal.value()!.version, details);
        await this.router.navigate(['/cymbals', id]);
      } else {
        const created = await this.api.register(
          details,
          this.assessing() ? assessmentInput(this.assessment) : null,
        );
        await this.router.navigate(['/cymbals', created]);
      }
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
    }
  }

  private details(): CymbalDetails {
    const value = this.form.getRawValue();
    return {
      ...value,
      nickname: value.nickname || null,
      serialNumber: value.serialNumber || null,
      finish: value.finish || null,
      markings: value.markings || null,
      notes: value.notes || null,
    };
  }
}
