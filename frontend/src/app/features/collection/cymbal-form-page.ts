import { Typed as TypedInput, Unsaved, protectUnsaved } from '../../shared/unsaved';
import { httpResource } from '@angular/common/http';
import {
  Component,
  DestroyRef,
  computed,
  effect,
  inject,
  input,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { AcquisitionForm } from '../acquisitions/acquisition-form';
import { AcquisitionInput, Source } from '../acquisitions/acquisitions.api';
import { DeliveryInput } from '../deliveries/deliveries.api';
import { DeliveryFields } from '../deliveries/delivery-fields';
import { DraftPanel } from '../ingestion/draft-panel';
import { Batch, BatchApi, isDiscarded } from '../ingestion/batch.api';
import {
  Confirmation,
  DELIVERY_FIELDS,
  Decided,
  Draft,
  IngestionApi,
  MODEL_FIELDS,
  PURCHASE_FIELDS,
  Proposal,
  ProposedField,
} from '../ingestion/ingestion.api';
import { DraftPrice } from '../pricing/draft-price';
import { PricedCymbal } from '../pricing/pricing.api';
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
  WeightSource,
} from './collection.api';
import { ModelEditor, ModelSuggestion, sameText } from './model-editor';
import { WeightReasons } from './weight-reasons';
import { suggestedWeight } from './weight-suggestion';
import { Messages } from '../../shared/messages';
import { LocalNumberPipe, TranslatePipe, t, fromServer } from '../../shared/i18n/i18n';

const KEEP_MILLISECONDS = 1000;

const PURCHASE_NAMES: Partial<Record<ProposedField, keyof AcquisitionInput>> = {
  SOURCE: 'source',
  ACQUIRED_ON: 'acquiredOn',
  CURRENCY: 'currency',
  PRICE: 'price',
  SHIPPING: 'shipping',
  FEES_AND_TAXES: 'feesAndTaxes',
  SELLER: 'seller',
  ORDER_NUMBER: 'notes',
  ADVERTISED_CONDITION: 'advertisedCondition',
};

const DELIVERY_NAMES: Partial<Record<ProposedField, Exclude<keyof DeliveryInput, 'shipped'>>> = {
  EXPECTED_FROM: 'expectedFrom',
  EXPECTED_BY: 'expectedBy',
  CARRIER: 'carrier',
  TRACKING_NUMBER: 'trackingNumber',
};

/** Everything typed so far, as it is kept in a draft. */
interface Typed {
  details: ReturnType<CymbalFormPage['form']['getRawValue']>;
  /** Null while the section is closed. */
  assessment: ReturnType<ReturnType<typeof assessmentGroup>['getRawValue']> | null;
  purchase: Partial<AcquisitionInput> | null;
  /** Drafts from before deliveries were followed have neither. */
  delivery?: Partial<DeliveryInput> | null;
  listing?: boolean;
  model: ModelSuggestion | null;
  decided: Decided;
}

/**
 * Registers a cymbal, or edits one when the route carries an id. With a draft, files come first and
 * the cymbal, its purchase and the files are saved together.
 */
@Component({
  selector: 'cv-cymbal-form-page',
  imports: [
    TypedInput,
    TranslatePipe,
    AcquisitionForm,
    AssessmentFields,
    DeliveryFields,
    LocalNumberPipe,
    DraftPanel,
    DraftPrice,
    ModelEditor,
    ReactiveFormsModule,
    RouterLink,
    WeightReasons,
  ],
  templateUrl: './cymbal-form-page.html',
  styleUrl: './cymbal-form-page.scss',
})
export class CymbalFormPage {
  private readonly api = inject(CollectionApi);
  private readonly ingestions = inject(IngestionApi);
  private readonly batches = inject(BatchApi);
  private readonly router = inject(Router);
  private readonly unsaved = inject(Unsaved);
  private readonly messages = inject(Messages);

  readonly id = input<string>();
  readonly draft = input<string>();
  /** Set for a cymbal of a batch: it goes back to the others afterwards. */
  readonly batch = input<string>();

  protected readonly types = CYMBAL_TYPES;
  protected readonly describeError = describeError;
  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly addingModel = signal(false);
  protected readonly assessing = signal(false);
  protected readonly purchasing = signal(false);
  /** Whether it is still on its way. An email about a purchase usually comes before the parcel. */
  protected readonly waiting = signal(false);
  private readonly listingChoice = signal<boolean | null>(null);
  /** Something that is not here yet was usually bought to be sold. */
  protected readonly listing = computed(() => this.listingChoice() ?? this.waiting());
  protected readonly suggestedDelivery = signal<Partial<DeliveryInput> | undefined>(undefined);
  protected readonly suggestedModel = signal<ModelSuggestion | undefined>(undefined);
  protected readonly suggestedPurchase = signal<Partial<AcquisitionInput> | undefined>(undefined);
  private readonly panel = viewChild(DraftPanel);
  private readonly purchase = viewChild(AcquisitionForm);
  private readonly delivery = viewChild(DeliveryFields);
  private readonly modelEditor = viewChild(ModelEditor);
  private readonly price = viewChild(DraftPrice);

  protected readonly models = httpResource<CymbalModel[]>(() => '/api/cymbal-models');
  protected readonly manufacturers = httpResource<Manufacturer[]>(() => '/api/manufacturers');
  protected readonly cymbal = httpResource<Cymbal>(() =>
    this.id() ? `/api/cymbals/${this.id()}` : undefined,
  );

  protected readonly session = httpResource<Draft>(() =>
    this.draft() ? `/api/ingestions/${this.draft()}` : undefined,
  );

  private readonly all = httpResource<Batch>(() =>
    this.batch() ? `/api/batches/${this.batch()}` : undefined,
  );
  /** Which of how many this is. */
  protected readonly counted = computed(() => {
    const drafts = this.all.hasValue()
      ? this.all.value().drafts.filter((each) => !isDiscarded(each))
      : [];
    const index = drafts.findIndex((each) => each.id === this.draft());
    return index < 0 ? null : { number: index + 1, count: drafts.length };
  });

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
    weightSource: new FormControl<WeightSource | ''>('', { nonNullable: true }),
    productionYear: new FormControl<number | null>(null, [
      Validators.min(1600),
      Validators.max(9999),
      Validators.pattern(/^\d+$/),
    ]),
    finish: new FormControl('', { nonNullable: true }),
    markings: new FormControl('', { nonNullable: true }),
    notes: new FormControl('', { nonNullable: true }),
  });

  private readonly typedBefore = computed<Typed | null>(() => {
    const form = this.session.hasValue() ? this.session.value().form : null;
    return form ? (JSON.parse(form) as Typed) : null;
  });
  protected readonly earlier = computed(() => this.typedBefore()?.decided ?? {});
  /** Null until the first attempt to keep what was typed. */
  protected readonly kept = signal<boolean | null>(null);
  private restored = false;

  private readonly modelId = signal('');
  protected readonly weight = suggestedWeight(() => {
    const model =
      !this.id() && this.models.hasValue()
        ? this.models.value().find((each) => each.id === this.modelId())
        : undefined;
    return model
      ? {
          manufacturer: model.manufacturerName,
          productLine: model.productLine,
          name: model.name,
          type: model.type,
          diameterInches: String(model.diameterInches),
          alloy: model.alloy,
        }
      : null;
  });
  /** What was filled in here without the owner. */
  private readonly filledWeight = signal<number | null>(null);
  private readonly currentWeight = signal<number | null>(null);
  protected readonly weightIsSuggested = computed(
    () => this.filledWeight() !== null && this.filledWeight() === this.currentWeight(),
  );

  // As text, because equal cymbals are different objects.
  private readonly pricedAs = signal<string | null>(null);
  /** What the price depends on, as it was typed a moment ago. */
  protected readonly priced = computed(() => {
    const cymbal = this.pricedAs();
    return cymbal ? (JSON.parse(cymbal) as PricedCymbal) : null;
  });

  constructor() {
    // A draft keeps itself, unless the server can't be reached.
    protectUnsaved(() => (this.id() ? this.form.dirty : this.kept() === false));
    effect(() => {
      if (this.session.hasValue() && !this.restored) {
        this.restored = true;
        const before = this.typedBefore();
        if (before) {
          untracked(() => this.restore(before));
        } else if (this.session.value().email) {
          this.purchasing.set(true);
          this.waiting.set(true);
        }
      }
    });
    const { modelId, weightGrams } = this.form.controls;
    modelId.valueChanges.pipe(takeUntilDestroyed()).subscribe((id) => {
      this.modelId.set(id);
      this.lookAtPrice();
    });
    weightGrams.valueChanges
      .pipe(takeUntilDestroyed())
      .subscribe((grams) => this.currentWeight.set(grams));
    effect(() => {
      const estimate = this.weight.estimate();
      const searching = this.weight.searching();
      untracked(() => !searching && this.fillWeight(estimate?.likely ?? null));
    });
    const timer = setInterval(() => {
      this.lookAtPrice();
      void this.keep();
    }, KEEP_MILLISECONDS);
    inject(DestroyRef).onDestroy(() => {
      clearInterval(timer);
      this.pauses = 0;
      void this.keep();
    });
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
          weightSource: cymbal.weightSource ?? '',
          productionYear: cymbal.productionYear,
          finish: cymbal.finish ?? '',
          markings: cymbal.markings ?? '',
          notes: cymbal.notes ?? '',
        });
        this.form.markAsPristine();
      }
    });
  }

  private lookAtPrice(): void {
    const model =
      this.draft() && !this.id() && !this.addingModel() && this.models.hasValue()
        ? this.models.value().find((each) => each.id === this.form.controls.modelId.value)
        : undefined;
    this.pricedAs.set(model ? JSON.stringify(this.pricedCymbal(model)) : null);
  }

  private pricedCymbal(model: CymbalModel): PricedCymbal {
    const assessment = this.assessing() ? this.assessment.getRawValue() : null;
    const purchase = this.purchasing() ? this.purchase()?.current() : null;
    const { price, currency } = purchase ?? {};
    const amount = (value: number | null | undefined) => (value && value > 0 ? value : null);
    return {
      manufacturer: model.manufacturerName,
      productLine: model.productLine,
      modelName: model.name,
      type: model.type,
      diameterInches: model.diameterInches,
      grade: assessment?.grade || null,
      defects: assessment?.defects.length ?? 0,
      paid:
        typeof price === 'number' && price >= 0 && currency
          ? {
              acquiredOn: purchase?.acquiredOn || null,
              currency,
              price,
              shipping: purchase?.shipping === 0 ? 0 : amount(purchase?.shipping),
              feesAndTaxes: purchase?.feesAndTaxes === 0 ? 0 : amount(purchase?.feesAndTaxes),
            }
          : null,
    };
  }

  /** Only into an empty field, or in place of an earlier suggestion. */
  private fillWeight(grams: number | null): void {
    const { weightGrams, weightSource } = this.form.controls;
    const free = this.weightIsSuggested() || (weightGrams.value === null && weightGrams.pristine);
    if (this.id() || !free || weightGrams.value === grams) {
      return;
    }
    this.filledWeight.set(grams);
    weightGrams.setValue(grams);
    weightSource.setValue(grams === null ? '' : 'ESTIMATED');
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
    }
    if (chosen.some((each) => PURCHASE_FIELDS.includes(each.field))) {
      this.fillPurchase(values);
    }
    if (chosen.some((each) => DELIVERY_FIELDS.includes(each.field))) {
      this.fillDelivery(values);
    }
    chosen.forEach((each) => this.fillField(each));
  }

  protected readonly isEmpty = (field: ProposedField): boolean => {
    if (MODEL_FIELDS.includes(field)) {
      return !this.form.controls.modelId.value && !this.addingModel();
    }
    const purchase = PURCHASE_NAMES[field];
    if (purchase) {
      return this.purchase()?.isEmpty(purchase) ?? true;
    }
    const delivery = DELIVERY_NAMES[field];
    if (delivery) {
      return !(this.delivery()?.current() ?? this.suggestedDelivery())?.[delivery];
    }
    const { finish, markings, serialNumber, notes, weightGrams, productionYear } =
      this.form.controls;
    const control = {
      FINISH: finish,
      MARKINGS: markings,
      SERIAL_NUMBER: serialNumber,
      NOTES: notes,
      WEIGHT_GRAMS: weightGrams,
      PRODUCTION_YEAR: productionYear,
      CONDITION_GRADE: this.assessment.controls.grade,
    }[field as string];
    if (field === 'WEIGHT_GRAMS' && this.weightIsSuggested()) {
      return true;
    }
    return (control?.value ?? '') === '';
  };

  private typed(): Typed {
    return {
      details: this.form.getRawValue(),
      assessment: this.assessing() ? this.assessment.getRawValue() : null,
      purchase: this.purchasing()
        ? (this.purchase()?.current() ?? this.suggestedPurchase() ?? {})
        : null,
      delivery: this.waiting()
        ? (this.delivery()?.current() ?? this.suggestedDelivery() ?? {})
        : null,
      listing: this.listing(),
      model: this.addingModel()
        ? (this.modelEditor()?.current() ?? this.suggestedModel() ?? {})
        : null,
      decided: this.panel()?.decided() ?? {},
    };
  }

  private restore({ details, assessment, purchase, delivery, listing, model }: Typed): void {
    this.form.patchValue(details);
    if (assessment) {
      this.assessing.set(true);
      this.assessment.patchValue(assessment);
      assessment.defects.forEach((each) =>
        this.assessment.controls.defects.push(defectGroup(each.type, each.description)),
      );
    }
    if (purchase) {
      this.purchasing.set(true);
      this.suggestedPurchase.set(purchase);
    }
    if (delivery) {
      this.waiting.set(true);
      this.suggestedDelivery.set(delivery);
    }
    this.listingChoice.set(listing ?? null);
    if (model) {
      this.suggestedModel.set(model);
      this.addingModel.set(true);
    }
  }

  private lastKept: string | null = null;
  private pauses = 0;
  /** It must arrive before a sheet, or it would look like a later change. */
  private keeping: Promise<void> = Promise.resolve();

  /** Looks once a second, which covers every field without listening to each. */
  private async keep(): Promise<void> {
    const draft = this.draft();
    const session = this.session.hasValue() ? this.session.value() : null;
    const finished = session?.status === 'CONFIRMED' || session?.status === 'DISCARDED';
    if (!draft || !this.ready() || !this.restored || finished || this.busy() || this.pauses-- > 0) {
      return;
    }
    const now = JSON.stringify(this.typed());
    if (now === (this.lastKept ?? session?.form)) {
      this.pauses = 0;
      return;
    }
    this.pauses = 5;
    this.keeping = this.ingestions.keepForm(draft, now).then(
      () => {
        this.lastKept = now;
        this.kept.set(true);
        this.pauses = 0;
      },
      () => this.kept.set(false),
    );
    await this.keeping;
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
    const order = values.get('ORDER_NUMBER');
    const notes = this.purchase()?.current().notes ?? this.suggestedPurchase()?.notes;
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
        // A purchase has no field of its own for it. The owner's notes stay.
        notes: order && [notes, t('Order number: {0}', order)].filter(Boolean).join('\n'),
      }),
    );
  }

  private fillDelivery(values: Map<ProposedField, string>): void {
    const tracking = values.get('TRACKING_NUMBER');
    this.purchasing.set(true);
    this.waiting.set(true);
    this.suggestedDelivery.set(
      present({
        shipped: tracking ? true : undefined,
        expectedFrom: values.get('EXPECTED_FROM'),
        expectedBy: values.get('EXPECTED_BY'),
        carrier: values.get('CARRIER'),
        trackingNumber: tracking,
      }),
    );
  }

  protected chooseListing(wanted: boolean): void {
    this.listingChoice.set(wanted);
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
        // Read from a picture or an advertisement, so nobody has weighed this cymbal yet.
        controls.weightSource.setValue('ESTIMATED');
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
    delivery: DeliveryInput | null,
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
      ORDER_NUMBER: purchase?.notes?.includes(suggested) ? suggested : null,
      ADVERTISED_CONDITION: purchase?.advertisedCondition,
      EXPECTED_FROM: delivery?.expectedFrom,
      EXPECTED_BY: delivery?.expectedBy,
      CARRIER: delivery?.carrier,
      TRACKING_NUMBER: delivery?.trackingNumber,
    };
    return values[field]?.toString() || null;
  }

  private confirmation(
    details: CymbalDetails,
    acquisition: AcquisitionInput | null,
    delivery: DeliveryInput | null,
  ): Confirmation {
    return {
      details,
      initialAssessment: this.assessing() ? assessmentInput(this.assessment) : null,
      acquisition: acquisition && { ...acquisition, delivery },
      prepareListing: this.listing(),
      label: this.panel()!.label()?.choice() ?? null,
      decisions: this.panel()!.decisions((field, suggested) =>
        this.finalValue(field, suggested, details, acquisition, delivery),
      ),
    };
  }

  /** Registers a cymbal of a scan, and goes back to the others. */
  private async registerScanned(
    batch: string,
    draft: string,
    checked: Confirmation,
  ): Promise<void> {
    await this.keeping;
    const form = JSON.stringify(this.typed());
    await this.batches.saveSheet(batch, draft, form, checked);
    this.lastKept = form;
    const [result] = await this.batches.register(batch, [draft]);
    if (result.problem) {
      this.error.set(fromServer(result.problem));
      this.panel()?.label()?.reload();
    } else {
      this.unsaved.settle();
      await this.router.navigate(['/scan', batch]);
    }
  }

  protected async save(): Promise<void> {
    this.form.markAllAsTouched();
    this.assessment.markAllAsTouched();
    if (this.form.controls.modelId.invalid) {
      this.error.set(t('Choose the model of this cymbal first.'));
      return;
    }
    if (this.form.invalid || (this.assessing() && this.assessment.invalid)) {
      this.error.set(t('Check the highlighted fields.'));
      return;
    }
    if (this.panel()?.uploading()) {
      this.error.set(t('Wait until your files have been uploaded.'));
      return;
    }
    const question = this.panel()?.label()?.undecided();
    if (question) {
      this.error.set(t(question));
      return;
    }
    this.lookAtPrice();
    if (!this.id() && !this.price()?.approved()) {
      this.error.set(t('Approve a selling price first.'));
      return;
    }
    const purchase = this.purchasing() ? this.purchase()!.read() : null;
    if (this.purchasing() && !purchase) {
      this.error.set(t('Check the highlighted fields of the purchase.'));
      return;
    }
    const delivery = purchase && this.waiting() ? this.delivery()!.read() : null;
    if (purchase && this.waiting() && !delivery) {
      this.error.set(t('Check the days of the delivery.'));
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      const id = this.id();
      const details = this.details();
      if (id) {
        await this.api.update(id, this.cymbal.value()!.version, details);
        this.unsaved.settle();
        await this.router.navigate(['/cymbals', id]);
        this.messages.say(t('Saved.'));
      } else if (this.batch()) {
        const checked = this.confirmation(details, purchase, delivery);
        await this.registerScanned(this.batch()!, this.draft()!, checked);
      } else {
        const confirmed = await this.ingestions.confirm(
          this.draft()!,
          this.confirmation(details, purchase, delivery),
        );
        this.unsaved.settle();
        if (confirmed.listingId) {
          await this.router.navigate(['/sales', confirmed.listingId]);
        } else if (delivery) {
          await this.router.navigate(['/cymbals', confirmed.cymbalId]);
        } else {
          await this.findPlace(confirmed.cymbalId);
        }
      }
    } catch (error) {
      this.error.set(describeError(error));
      this.panel()?.label()?.reload();
    } finally {
      this.busy.set(false);
    }
  }

  /** The cymbal is registered now. Where to put it is the next question, and it can wait. */
  private findPlace(cymbal: string): Promise<boolean> {
    return this.router.navigate(['/storage/place', cymbal], { queryParams: { registered: 1 } });
  }

  private details(): CymbalDetails {
    const value = this.form.getRawValue();
    return {
      ...value,
      nickname: value.nickname || null,
      serialNumber: value.serialNumber || null,
      weightSource: (value.weightGrams !== null && value.weightSource) || null,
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
