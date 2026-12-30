import { httpResource } from '@angular/common/http';
import {
  Component,
  computed,
  inject,
  input,
  linkedSignal,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { FromServerPipe, TranslatePipe } from '../../shared/i18n/i18n';
import { SOURCES } from '../acquisitions/acquisitions.api';
import { CYMBAL_TYPES, GRADES, options } from '../collection/collection.api';
import { WeightReasons } from '../collection/weight-reasons';
import { suggestedWeight } from '../collection/weight-suggestion';
import { Batch, BatchApi, BatchDraft, isBeingRead, isRegistered } from '../ingestion/batch.api';
import {
  CONFIDENCES,
  DELIVERY_FIELDS,
  Draft,
  FIELDS,
  IngestionApi,
  MODEL_FIELDS,
  PURCHASE_FIELDS,
  Proposal,
  ProposedField,
  describeValue,
} from '../ingestion/ingestion.api';
import { DraftLabel } from '../ingestion/draft-label';
import { MediaItem } from '../media/media.api';
import { PhotoOrientationControl } from '../media/photo-orientation';
import { watchProcessing } from '../media/watch-processing';
import { DraftPrice } from '../pricing/draft-price';
import { PricedCymbal } from '../pricing/pricing.api';
import { PhotoMover, Target } from './photo-mover';

/** The least that names a cymbal. */
const NEEDED: readonly ProposedField[] = MODEL_FIELDS.filter((each) => each !== 'ALLOY');
const RANK = { HIGH: 0, MEDIUM: 1, LOW: 2 };
const CHOICES: Partial<Record<ProposedField, () => { value: string; label: string }[]>> = {
  TYPE: () => options(CYMBAL_TYPES),
  CONDITION_GRADE: () => options(GRADES),
  SOURCE: () => options(SOURCES),
};
const INPUTS: Partial<Record<ProposedField, 'number' | 'date'>> = {
  DIAMETER_INCHES: 'number',
  WEIGHT_GRAMS: 'number',
  PRODUCTION_YEAR: 'number',
  PRICE: 'number',
  SHIPPING: 'number',
  FEES_AND_TAXES: 'number',
  ACQUIRED_ON: 'date',
  EXPECTED_FROM: 'date',
  EXPECTED_BY: 'date',
};

interface Row {
  field: ProposedField;
  /** The surest one first. */
  found: Proposal[];
  picked: Proposal | null;
  typing: boolean;
  typed: string;
  needed: boolean;
}

/** What was read about one cymbal. The owner approves it, or says what is wrong. */
@Component({
  selector: 'cv-scan-card',
  imports: [
    DraftLabel,
    DraftPrice,
    FromServerPipe,
    PhotoMover,
    PhotoOrientationControl,
    RouterLink,
    TranslatePipe,
    WeightReasons,
  ],
  templateUrl: './scan-card.html',
  styleUrl: './scan-card.scss',
})
export class ScanCard {
  private readonly api = inject(BatchApi);
  private readonly ingestions = inject(IngestionApi);

  readonly batch = input.required<Batch>();
  readonly draft = input.required<BatchDraft>();
  readonly number = input.required<number>();
  /** The other cymbals that its photos could belong to. */
  readonly targets = input.required<Target[]>();
  /** Approved, sent back or removed: the owner can go on with the next one. */
  readonly settled = output<void>();
  readonly changed = output<void>();

  protected readonly describeError = describeError;
  protected readonly describeValue = describeValue;
  protected readonly fields = FIELDS;
  protected readonly confidences = CONFIDENCES;
  protected readonly inputs = INPUTS;
  protected readonly choices = CHOICES;
  protected readonly isRegistered = isRegistered;
  protected readonly isBeingRead = isBeingRead;

  /** Every answer about the batch brings new objects, and those must not load this again. */
  private readonly id = computed(() => this.draft().id);
  protected readonly session = httpResource<Draft>(() => `/api/ingestions/${this.id()}`);
  private readonly files = httpResource<MediaItem[]>(() => `/api/ingestions/${this.id()}/files`);
  protected readonly photos = linkedSignal<MediaItem[] | undefined, MediaItem[]>({
    source: () => (this.files.hasValue() ? this.files.value() : undefined),
    computation: (now, before) => now ?? before?.value ?? [],
  });
  private readonly lookingAt = signal<string | null>(null);
  protected readonly photo = computed(
    () =>
      this.photos().find((each) => each.id === this.lookingAt()) ??
      this.photos().find((each) => each.cover) ??
      this.photos()[0],
  );
  private lastRefresh = 0;

  private readonly proposals = computed(() =>
    this.session.hasValue() ? this.session.value().proposals : [],
  );
  private readonly picks = signal<ReadonlyMap<ProposedField, string>>(new Map());
  private readonly leftOut = signal<ReadonlySet<string>>(new Set());
  private readonly typed = signal<ReadonlyMap<ProposedField, string>>(new Map());
  protected readonly weighed = signal(false);

  protected readonly damage = computed(() =>
    this.proposals()
      .filter((each) => each.field === 'DEFECT')
      .map((proposal) => ({ proposal, used: !this.leftOut().has(proposal.id) })),
  );

  protected readonly weight = suggestedWeight(
    () => {
      if (this.isRegistered(this.draft()) || this.weightWasFound()) {
        return null;
      }
      const value = (field: ProposedField) => this.value(field);
      return {
        manufacturer: value('MANUFACTURER'),
        productLine: value('PRODUCT_LINE'),
        name: value('MODEL_NAME'),
        type: value('TYPE'),
        diameterInches: value('DIAMETER_INCHES'),
        alloy: value('ALLOY') || null,
      };
    },
    () => MODEL_FIELDS.some((field) => this.typed().has(field)),
  );
  private readonly weightWasFound = computed(() =>
    this.proposals().some((each) => each.field === 'WEIGHT_GRAMS'),
  );
  /** Whether the weight that is shown was estimated, and the owner didn't change it. */
  protected readonly weightIsSuggested = computed(
    () => !!this.weight.estimate() && !this.weightWasFound() && !this.typed().has('WEIGHT_GRAMS'),
  );

  protected readonly rows = computed<Row[]>(() => {
    const rows = (Object.keys(FIELDS) as ProposedField[])
      .filter((field) => field !== 'DEFECT')
      .map((field) => {
        const found = this.found(field);
        const picked = this.pickedOf(field, found);
        const typed = this.typed().get(field);
        const unused = typed !== undefined || !picked || this.leftOut().has(field);
        return { field, found, picked: unused ? null : picked, typed: typed ?? '' };
      });
    const estimate = this.weight.estimate();
    const weight = rows.find((row) => row.field === 'WEIGHT_GRAMS')!;
    if (estimate && !weight.found.length && !this.typed().has('WEIGHT_GRAMS')) {
      weight.typed = String(estimate.likely);
    }
    const has = (fields: readonly ProposedField[]) =>
      rows.some((row) => fields.includes(row.field) && (row.picked || row.typed.trim()));
    const needed = new Set<ProposedField>(NEEDED);
    if (this.damage().some((each) => each.used)) {
      needed.add('CONDITION_GRADE');
    }
    if (has(['PRICE', 'SHIPPING', 'FEES_AND_TAXES'])) {
      needed.add('CURRENCY');
    }
    return rows
      .filter(({ field, found }) => found.length || needed.has(field) || field === 'WEIGHT_GRAMS')
      .map((row) => ({
        ...row,
        needed: needed.has(row.field),
        typing:
          !row.picked &&
          (this.typed().has(row.field) || !row.found.length || needed.has(row.field)),
      }));
  });
  protected readonly groups = computed(() => {
    const purchase = [...PURCHASE_FIELDS, ...DELIVERY_FIELDS];
    return [
      { name: 'cymbal', rows: this.rows().filter((each) => !purchase.includes(each.field)) },
      { name: 'purchase', rows: this.rows().filter((each) => purchase.includes(each.field)) },
    ];
  });
  protected readonly missing = computed(() =>
    this.rows()
      .filter((row) => row.needed && !row.picked && !row.typed.trim())
      .map((row) => FIELDS[row.field])
      .join(', '),
  );
  protected readonly hasWeight = computed(() =>
    this.rows().some((row) => row.field === 'WEIGHT_GRAMS' && (row.picked || row.typed.trim())),
  );
  protected readonly label = viewChild(DraftLabel);
  protected readonly price = viewChild(DraftPrice);
  /** What its price depends on, as it is shown now. */
  protected readonly priced = computed(() =>
    pricedCymbal((field) => this.value(field), this.damage().filter((each) => each.used).length),
  );
  protected readonly isTyping = computed(() => this.typed().size > 0);
  protected readonly otherNames = computed(
    () => new Map(this.targets().map((each) => [each.id, each.label])),
  );
  protected readonly noting = signal(false);
  protected readonly moving = signal(false);
  protected readonly removing = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  constructor() {
    // A photo that is turned gets prepared once more.
    watchProcessing(this.photos, () => this.files.reload());
  }

  private found(field: ProposedField): Proposal[] {
    return this.proposals()
      .filter((each) => each.field === field)
      .sort((a, b) => RANK[a.confidence] - RANK[b.confidence]);
  }

  private pickedOf(field: ProposedField, found: Proposal[]): Proposal | undefined {
    return found.find((each) => each.id === this.picks().get(field)) ?? found[0];
  }

  private value(field: ProposedField): string {
    return this.typed().get(field)?.trim() ?? this.best(field);
  }

  /** What was read and is used, or nothing. */
  private best(field: ProposedField): string {
    const picked = this.leftOut().has(field) ? null : this.pickedOf(field, this.found(field));
    return picked?.value ?? '';
  }

  protected reloadPhotos(): void {
    this.files.reload();
  }

  protected look(id: string): void {
    this.lookingAt.set(id);
  }

  protected pick(field: ProposedField, id: string): void {
    this.picks.update((all) => new Map(all).set(field, id));
  }

  protected type(field: ProposedField, value: string): void {
    this.typed.update((all) => new Map(all).set(field, value));
  }

  /** Back to what was found. */
  protected untype(field: ProposedField): void {
    this.typed.update((all) => {
      const next = new Map(all);
      next.delete(field);
      return next;
    });
  }

  /** A field, or the id of a possible damage. */
  protected leaveOut(what: string, out: boolean): void {
    this.leftOut.update((all) => {
      const next = new Set(all);
      if (out) {
        next.add(what);
      } else {
        next.delete(what);
      }
      return next;
    });
  }

  protected approve(): Promise<void> {
    return this.run(async () => {
      const entered = this.rows().filter((row) => !row.picked && row.typed.trim());
      await this.api.approve(this.batch().id, this.draft().id, {
        proposals: [
          ...this.rows().flatMap((row) => row.picked?.id ?? []),
          ...this.damage().flatMap((each) => (each.used ? each.proposal.id : [])),
        ],
        entered: Object.fromEntries(entered.map((row) => [row.field, row.typed.trim()])),
        weighed: this.weighed() && this.hasWeight() && !this.weightIsSuggested(),
        label: this.label()?.choice() ?? null,
      });
      this.settled.emit();
    });
  }

  /** What was already typed or left out here belongs to the note, or it would be lost. */
  protected sendBack(note: string): Promise<void> {
    return this.run(async () => {
      const short = (value: string) => value.trim().slice(0, 80);
      const corrections = this.rows().flatMap((row) => {
        if (row.field === 'WEIGHT_GRAMS' && this.weightIsSuggested()) {
          return [];
        }
        if (!row.picked && row.typed.trim()) {
          return [`${FIELDS[row.field]}: ${short(row.typed)}`];
        }
        return !row.picked && row.found.length
          ? [`✗ ${FIELDS[row.field]}: ${short(describeValue(row.found[0]))}`]
          : [];
      });
      await this.api.correct(
        this.batch().id,
        this.draft().id,
        [note.trim(), ...corrections].filter(Boolean).join('\n'),
      );
      this.settled.emit();
    });
  }

  protected readAgain(): Promise<void> {
    return this.run(async () => {
      await this.ingestions.analyze(this.draft().id, null);
      this.settled.emit();
    });
  }

  protected remove(): Promise<void> {
    return this.run(async () => {
      await this.api.removeDraft(this.batch().id, this.draft().id);
      this.settled.emit();
    });
  }

  protected moved(): void {
    this.moving.set(false);
    this.files.reload();
    this.changed.emit();
  }

  /** Links expire, so a picture that fails to load gets one new set of links. */
  protected refreshLinks(): void {
    if (Date.now() - this.lastRefresh > 30_000) {
      this.lastRefresh = Date.now();
      this.files.reload();
    }
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await action();
    } catch (error) {
      this.error.set(describeError(error));
      // Another cymbal may have got the label in the meantime.
      this.label()?.reload();
      this.changed.emit();
    } finally {
      this.busy.set(false);
    }
  }
}

/** Null while the model is not named completely. */
function pricedCymbal(
  value: (field: ProposedField) => string,
  defects: number,
): PricedCymbal | null {
  const size = Number(value('DIAMETER_INCHES'));
  const amount = (field: ProposedField) => (value(field) ? Number(value(field)) : null);
  const [manufacturer, productLine, modelName, type] = (
    ['MANUFACTURER', 'PRODUCT_LINE', 'MODEL_NAME', 'TYPE'] as const
  ).map(value);
  if (!manufacturer || !productLine || !modelName || !type || !(size >= 4 && size <= 80)) {
    return null;
  }
  const price = amount('PRICE');
  const currency = value('CURRENCY').toUpperCase();
  return {
    manufacturer,
    productLine,
    modelName,
    type,
    diameterInches: size,
    grade: value('CONDITION_GRADE') || null,
    defects,
    paid:
      price !== null && /^[A-Z]{3}$/.test(currency)
        ? {
            acquiredOn: value('ACQUIRED_ON') || null,
            currency,
            price,
            shipping: amount('SHIPPING'),
            feesAndTaxes: amount('FEES_AND_TAXES'),
          }
        : null,
  };
}
