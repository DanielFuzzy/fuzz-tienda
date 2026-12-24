import { DecimalPipe } from '@angular/common';
import { httpResource } from '@angular/common/http';
import { Component, computed, effect, inject, input, signal, viewChild } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { AcquisitionForm } from '../acquisitions/acquisition-form';
import { AcquisitionInput, Source } from '../acquisitions/acquisitions.api';
import { DraftPanel } from '../ingestion/draft-panel';
import { DraftStarter } from '../ingestion/draft-starter';
import {
  Draft,
  IngestionApi,
  MODEL_FIELDS,
  PURCHASE_FIELDS,
  Proposal,
  ProposedField,
} from '../ingestion/ingestion.api';
import { AssessmentFields, assessmentGroup, assessmentInput, defectGroup } from './assessment-form';
import {
  CYMBAL_TYPES,
  CollectionApi,
  Cymbal,
  CymbalDetails,
  CymbalModel,
  CymbalType,
  DefectType,
  Grade,
  Manufacturer,
} from './collection.api';
import { ModelEditor, ModelSuggestion, sameText } from './model-editor';

/**
 * Registers a cymbal, or edits one when the route carries an id. With a draft, files come first and
 * the cymbal, its purchase and the files are saved together.
 */
@Component({
  selector: 'cv-cymbal-form-page',
  imports: [
    AcquisitionForm,
    AssessmentFields,
    DecimalPipe,
    DraftPanel,
    DraftStarter,
    ModelEditor,
    ReactiveFormsModule,
    RouterLink,
  ],
  templateUrl: './cymbal-form-page.html',
  styleUrl: './cymbal-form-page.scss',
})
export class CymbalFormPage {
  private readonly api = inject(CollectionApi);
  private readonly ingestions = inject(IngestionApi);
  private readonly router = inject(Router);

  readonly id = input<string>();
  readonly draft = input<string>();

  protected readonly types = CYMBAL_TYPES;
  protected readonly describeError = describeError;
  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly addingModel = signal(false);
  protected readonly assessing = signal(false);
  protected readonly purchasing = signal(false);
  protected readonly suggestedModel = signal<ModelSuggestion | undefined>(undefined);
  protected readonly suggestedPurchase = signal<Partial<AcquisitionInput> | undefined>(undefined);
  private readonly panel = viewChild(DraftPanel);
  private readonly purchase = viewChild(AcquisitionForm);

  protected readonly models = httpResource<CymbalModel[]>(() => '/api/cymbal-models');
  protected readonly manufacturers = httpResource<Manufacturer[]>(() => '/api/manufacturers');
  protected readonly cymbal = httpResource<Cymbal>(() =>
    this.id() ? `/api/cymbals/${this.id()}` : undefined,
  );

  protected readonly session = httpResource<Draft>(() =>
    this.draft() ? `/api/ingestions/${this.draft()}` : undefined,
  );

  protected readonly loadError = computed(
    () =>
      this.models.error() ??
      this.manufacturers.error() ??
      this.cymbal.error() ??
      this.session.error(),
  );
  protected readonly ready = computed(
    () =>
      this.models.hasValue() &&
      this.manufacturers.hasValue() &&
      (!this.id() || this.cymbal.hasValue()) &&
      (!this.draft() || this.session.hasValue()),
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
    // Receipts need a purchase to belong to.
    effect(() => {
      if (this.panel()?.hasEvidence()) {
        this.purchasing.set(true);
      }
    });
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

  /** Puts chosen suggestions into the form, where the owner can still change them. */
  protected fill(chosen: Proposal[]): void {
    const values = new Map(chosen.map((each) => [each.field, each.value]));
    if (chosen.some((each) => MODEL_FIELDS.includes(each.field))) {
      this.fillModel(values);
    } else if (chosen.some((each) => PURCHASE_FIELDS.includes(each.field))) {
      this.fillPurchase(values);
    } else {
      chosen.forEach((each) => this.fillField(each));
    }
  }

  private fillModel(values: Map<ProposedField, string>): void {
    const suggestion: ModelSuggestion = present({
      manufacturer: values.get('MANUFACTURER'),
      productLine: values.get('PRODUCT_LINE'),
      name: values.get('MODEL_NAME'),
      type: values.get('TYPE') as CymbalType | undefined,
      diameterInches: numberOf(values.get('DIAMETER_INCHES')),
      alloy: values.get('ALLOY'),
    });
    const { manufacturer, productLine, name, type, diameterInches } = suggestion;
    const known =
      manufacturer && productLine && name && diameterInches
        ? this.models
            .value()!
            .find(
              (model) =>
                sameText(model.manufacturerName, manufacturer) &&
                sameText(model.productLine, productLine) &&
                sameText(model.name, name) &&
                model.diameterInches === diameterInches &&
                (!type || model.type === type),
            )
        : undefined;
    if (known) {
      this.form.controls.modelId.setValue(known.id);
      this.addingModel.set(false);
    } else {
      this.suggestedModel.set(suggestion);
      this.addingModel.set(true);
    }
  }

  private fillPurchase(values: Map<ProposedField, string>): void {
    this.purchasing.set(true);
    this.suggestedPurchase.set(
      present({
        source: values.get('SOURCE') as Source | undefined,
        acquiredOn: values.get('ACQUIRED_ON'),
        currency: values.get('CURRENCY'),
        price: numberOf(values.get('PRICE')),
        shipping: numberOf(values.get('SHIPPING')),
        feesAndTaxes: numberOf(values.get('FEES_AND_TAXES')),
        seller: values.get('SELLER'),
        advertisedCondition: values.get('ADVERTISED_CONDITION'),
      }),
    );
  }

  private fillField({ field, value, evidence }: Proposal): void {
    const controls = this.form.controls;
    switch (field) {
      case 'FINISH':
        return controls.finish.setValue(value);
      case 'MARKINGS':
        return controls.markings.setValue(value);
      case 'SERIAL_NUMBER':
        return controls.serialNumber.setValue(value);
      case 'NOTES':
        return controls.notes.setValue(value);
      case 'WEIGHT_GRAMS':
        return controls.weightGrams.setValue(Number(value));
      case 'PRODUCTION_YEAR':
        return controls.productionYear.setValue(Number(value));
      case 'CONDITION_GRADE':
        this.assessing.set(true);
        return this.assessment.controls.grade.setValue(value as Grade);
      case 'DEFECT':
        this.assessing.set(true);
        return this.assessment.controls.defects.push(defectGroup(value as DefectType, evidence));
    }
  }

  /** What the owner ended up with for a suggestion that was used, or null when it is gone. */
  private finalValue(
    field: ProposedField,
    suggested: string,
    details: CymbalDetails,
    purchase: AcquisitionInput | null,
  ): string | null {
    const model = this.models.value()!.find((each) => each.id === details.modelId);
    const assessment = this.assessing() ? this.assessment.getRawValue() : null;
    const values: Record<ProposedField, string | number | null | undefined> = {
      MANUFACTURER: model?.manufacturerName,
      PRODUCT_LINE: model?.productLine,
      MODEL_NAME: model?.name,
      TYPE: model?.type,
      DIAMETER_INCHES: model?.diameterInches,
      ALLOY: model?.alloy,
      FINISH: details.finish,
      MARKINGS: details.markings,
      SERIAL_NUMBER: details.serialNumber,
      WEIGHT_GRAMS: details.weightGrams,
      PRODUCTION_YEAR: details.productionYear,
      NOTES: details.notes,
      CONDITION_GRADE: assessment?.grade,
      DEFECT: assessment?.defects.find((each) => each.type === suggested)?.type,
      SOURCE: purchase?.source,
      ACQUIRED_ON: purchase?.acquiredOn,
      CURRENCY: purchase?.currency,
      PRICE: purchase?.price,
      SHIPPING: purchase?.shipping,
      FEES_AND_TAXES: purchase?.feesAndTaxes,
      SELLER: purchase?.seller,
      ADVERTISED_CONDITION: purchase?.advertisedCondition,
    };
    return values[field]?.toString() || null;
  }

  private confirmDraft(
    draft: string,
    details: CymbalDetails,
    acquisition: AcquisitionInput | null,
  ): Promise<string> {
    return this.ingestions.confirm(draft, {
      details,
      initialAssessment: this.assessing() ? assessmentInput(this.assessment) : null,
      acquisition,
      decisions: this.panel()!.decisions((field, suggested) =>
        this.finalValue(field, suggested, details, acquisition),
      ),
    });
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
    if (this.panel()?.uploading()) {
      this.error.set('Wait until your files have been uploaded.');
      return;
    }
    const purchase = this.purchasing() ? this.purchase()!.read() : null;
    if (this.purchasing() && !purchase) {
      this.error.set('Check the highlighted fields of the purchase.');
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
      } else if (this.draft()) {
        const created = await this.confirmDraft(this.draft()!, details, purchase);
        await this.router.navigate(['/cymbals', created]);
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

function numberOf(value: string | undefined): number | undefined {
  return value === undefined ? undefined : Number(value);
}

/** Leaves out what is not known, so that it doesn't empty a field. */
function present<T extends object>(values: { [K in keyof T]: T[K] | undefined }): Partial<T> {
  return Object.fromEntries(
    Object.entries(values).filter(([, value]) => value !== undefined),
  ) as Partial<T>;
}
