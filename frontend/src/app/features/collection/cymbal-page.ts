import { httpResource } from '@angular/common/http';
import { Typed } from '../../shared/unsaved';
import {
  Component,
  ElementRef,
  Injector,
  afterNextRender,
  computed,
  effect,
  inject,
  input,
  linkedSignal,
  signal,
  viewChild,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { ActivatedRoute, Params, RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { OpenDelivery } from '../deliveries/deliveries.api';
import { DeliveryCard } from '../deliveries/delivery-card';
import { Disc } from '../../shared/disc';
import { CymbalAcquisition } from '../acquisitions/cymbal-acquisition';
import { CymbalMedia } from '../media/cymbal-media';
import { CymbalSounds } from '../sounds/cymbal-sounds';
import { CymbalPhotoshoots } from '../studio/cymbal-shoots';
import { CymbalStudio } from '../studio/cymbal-studio';
import { MediaItem } from '../media/media.api';
import { CymbalLabel } from '../qr/cymbal-label';
import { SellButton } from '../sales/sell-button';
import { CymbalPlace } from '../storage/cymbal-place';
import { CymbalStorage } from '../storage/cymbal-storage';
import { CymbalDrawer } from '../storage/drawers/cymbal-drawer';
import { StorageUnit } from '../storage/storage.api';
import { CymbalPrice } from '../pricing/cymbal-price';
import { CymbalProfit } from '../pricing/cymbal-profit';
import { CymbalSales } from '../sales/cymbal-sales';
import { CymbalValuation } from '../valuation/cymbal-valuation';
import {
  AssessmentFields,
  AssessmentGroup,
  assessmentGroup,
  assessmentInput,
} from './assessment-form';
import {
  ARCHIVE_REASONS,
  ArchiveReason,
  Assessment,
  CYMBAL_TYPES,
  CollectionApi,
  Cymbal,
  DEFECTS,
  GRADES,
  options,
} from './collection.api';
import { SELLING_OVERVIEW, SELLING_STATES, Selling } from './selling';
import { formatMoney } from '../../shared/money';
import { WeightEstimatePanel } from './weight-estimate';
import {
  LocalDatePipe,
  LocalNumberPipe,
  Phrase,
  TranslatePipe,
  t,
  text,
} from '../../shared/i18n/i18n';

const SECTIONS = {
  summary: text('Summary'),
  photos: text('Photos and sound'),
  condition: text('Condition'),
  place: text('Place'),
  money: text('Money'),
} satisfies Record<string, Phrase>;
type Section = keyof typeof SECTIONS;

/** Other pages link straight to these. */
const WHERE: Record<string, Section> = {
  sounds: 'photos',
  storage: 'place',
  acquisition: 'money',
  valuation: 'money',
  profit: 'money',
  price: 'money',
  sale: 'money',
};

/** As long as the parts of the page above it take to load. */
const SETTLING = 3000;

/**
 * Goes to the anchor, which the browser has looked for before it was there. The parts above it
 * still grow, so it stays in sight until the visitor does something, or everything should be there.
 */
function keepInSight(host: HTMLElement, anchor: string): () => void {
  const show = () => document.getElementById(anchor)?.scrollIntoView();
  show();
  const grown = new ResizeObserver(show);
  const acts = ['wheel', 'touchstart', 'pointerdown', 'keydown'];
  const stop = () => {
    grown.disconnect();
    clearTimeout(timer);
    acts.forEach((each) => removeEventListener(each, stop));
  };
  const timer = setTimeout(stop, SETTLING);
  acts.forEach((each) => addEventListener(each, stop, { passive: true }));
  for (const part of host.children) {
    grown.observe(part);
  }
  return stop;
}

@Component({
  selector: 'cv-cymbal-page',
  imports: [
    Typed,
    TranslatePipe,
    AssessmentFields,
    CymbalAcquisition,
    CymbalDrawer,
    CymbalLabel,
    CymbalMedia,
    CymbalPlace,
    CymbalPhotoshoots,
    CymbalSounds,
    CymbalStudio,
    CymbalStorage,
    CymbalPrice,
    CymbalProfit,
    CymbalSales,
    CymbalValuation,
    DeliveryCard,
    LocalDatePipe,
    LocalNumberPipe,
    Disc,
    ReactiveFormsModule,
    RouterLink,
    SellButton,
    WeightEstimatePanel,
  ],
  templateUrl: './cymbal-page.html',
  styleUrl: './cymbal-page.scss',
})
export class CymbalPage {
  private readonly api = inject(CollectionApi);

  readonly id = input.required<string>();
  /** Query parameter. */
  readonly section = input<string>();

  private readonly fragment = toSignal(inject(ActivatedRoute).fragment);
  protected readonly sections = (Object.keys(SECTIONS) as Section[]).map((key) => ({
    key,
    label: SECTIONS[key],
  }));
  protected readonly current = computed<Section>(() => {
    const wanted = this.section();
    return wanted && Object.hasOwn(SECTIONS, wanted)
      ? (wanted as Section)
      : (WHERE[this.fragment() ?? ''] ?? 'summary');
  });

  protected readonly states = SELLING_STATES;
  protected readonly formatMoney = formatMoney;
  /** Asked for again with each section, because a price or a sale may be decided in one. */
  private readonly overview = httpResource<Selling[]>(() => {
    this.current();
    return SELLING_OVERVIEW;
  });
  private readonly everySale = linkedSignal<Selling[] | undefined, Selling[]>({
    source: () => (this.overview.hasValue() ? this.overview.value() : undefined),
    computation: (now, before) => now ?? before?.value ?? [],
  });
  protected readonly selling = computed(() =>
    this.everySale().find((each) => each.cymbalId === this.id()),
  );
  private readonly where = viewChild(CymbalPlace);

  /** What a buyer would ask for, each with the place to add it. Only once it is certain. */
  protected readonly missing = computed(() => {
    const open = (label: Phrase, section: Section) => ({
      label,
      link: ['/cymbals', this.id()],
      params: { section } as Params,
    });
    const files = this.media();
    const sale = this.selling();
    return [
      ...(files && !files.some((each) => each.kind === 'PHOTO')
        ? [open(text('A photo'), 'photos')]
        : []),
      ...(this.history.hasValue() && !this.history.value().length
        ? [open(text('The condition'), 'condition')]
        : []),
      ...(this.cymbal.hasValue() && this.cymbal.value().weightSource !== 'MEASURED'
        ? [
            {
              label: text('A measured weight'),
              link: ['/cymbals', this.id(), 'edit'],
              params: {} as Params,
            },
          ]
        : []),
      ...(sale && !sale.price && sale.availability !== 'RESERVED' && sale.availability !== 'SOLD'
        ? [open(text('A price'), 'money')]
        : []),
      ...(this.where()?.homeless()
        ? [
            {
              label: text('A storage place'),
              link: ['/storage/place', this.id()],
              params: {} as Params,
            },
          ]
        : []),
    ];
  });

  protected readonly types = CYMBAL_TYPES;
  protected readonly grades = GRADES;
  protected readonly defects = DEFECTS;
  protected readonly reasons = ARCHIVE_REASONS;
  protected readonly reasonOptions = options(ARCHIVE_REASONS);
  protected readonly describeError = describeError;

  protected readonly cymbal = httpResource<Cymbal>(() => `/api/cymbals/${this.id()}`);
  protected readonly history = httpResource<Assessment[]>(
    () => `/api/cymbals/${this.id()}/condition-assessments`,
  );

  protected readonly deliveries = httpResource<OpenDelivery[]>(() => '/api/deliveries');
  protected readonly onItsWay = computed(() =>
    this.deliveries.hasValue()
      ? this.deliveries.value().filter((each) => each.cymbal.id === this.id())
      : [],
  );
  private readonly purchases = viewChild(CymbalAcquisition);

  private readonly units = httpResource<StorageUnit[]>(() => '/api/storage/units');
  protected readonly hasStacks = computed(
    () => this.units.hasValue() && this.units.value().some((unit) => unit.stacks.length),
  );

  /** The new assessment being written, if any. */
  protected readonly draft = signal<AssessmentGroup | null>(null);
  protected readonly archiving = signal(false);
  protected readonly cover = signal<MediaItem | null>(null);
  protected readonly media = signal<MediaItem[] | null>(null);
  /** How many cut-outs were accepted since the page was opened. */
  protected readonly cutOuts = signal(0);
  protected readonly reason = new FormControl<ArchiveReason>('SOLD', { nonNullable: true });
  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);

  protected readonly specifications = computed(() => {
    if (!this.cymbal.hasValue()) {
      return [];
    }
    const cymbal = this.cymbal.value();
    return [
      { label: t('Type'), value: CYMBAL_TYPES[cymbal.model.type] },
      { label: t('Diameter'), value: `${cymbal.model.diameterInches}″` },
      { label: t('Alloy'), value: cymbal.model.alloy },
      { label: t('Finish'), value: cymbal.finish },
      {
        label: t('Weight'),
        value:
          cymbal.weightGrams &&
          (cymbal.weightSource === 'MEASURED'
            ? t('{0} g, measured', cymbal.weightGrams)
            : t('{0} g, not measured', cymbal.weightGrams)),
      },
      { label: t('Production year'), value: cymbal.productionYear },
      { label: t('Serial number'), value: cymbal.serialNumber },
      { label: t('Logos and markings'), value: cymbal.markings },
    ].filter((row) => row.value);
  });

  constructor() {
    const injector = inject(Injector);
    const host: HTMLElement = inject(ElementRef).nativeElement;
    effect((onCleanup) => {
      const anchor = this.fragment();
      if (anchor && this.cymbal.hasValue()) {
        let stop: (() => void) | undefined;
        onCleanup(() => stop?.());
        afterNextRender(() => (stop = keepInSight(host, anchor)), { injector });
      }
    });
  }

  protected deliveryChanged(): void {
    this.deliveries.reload();
    this.purchases()?.reload();
  }

  protected startAssessment(): void {
    this.draft.set(assessmentGroup());
  }

  protected async saveAssessment(draft: AssessmentGroup): Promise<void> {
    draft.markAllAsTouched();
    if (draft.invalid) {
      return;
    }
    if (await this.run(() => this.api.assess(this.id(), assessmentInput(draft)))) {
      this.draft.set(null);
      this.history.reload();
    }
  }

  protected async archive(): Promise<void> {
    if (await this.run(() => this.api.archive(this.id(), this.reason.value))) {
      this.archiving.set(false);
      this.draft.set(null);
      this.cymbal.reload();
    }
  }

  protected async restore(): Promise<void> {
    if (await this.run(() => this.api.restore(this.id()))) {
      this.cymbal.reload();
    }
  }

  private async run(action: () => Promise<unknown>): Promise<boolean> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await action();
      return true;
    } catch (error) {
      this.error.set(describeError(error));
      return false;
    } finally {
      this.busy.set(false);
    }
  }
}
