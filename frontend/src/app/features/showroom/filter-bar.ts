import { NgTemplateOutlet } from '@angular/common';
import {
  Component,
  DOCUMENT,
  DestroyRef,
  ElementRef,
  computed,
  inject,
  input,
  linkedSignal,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { LocalNumberPipe, TranslatePipe, t } from '../../shared/i18n/i18n';
import { CYMBAL_TYPES, GRADES } from '../collection/collection.api';
import { formatMoney } from '../../shared/money';
import { OrderButtons } from './order-buttons';
import { AVAILABILITIES, Exhibit, countOf, inches } from './showroom.api';
import {
  AVAILABLE,
  Choice,
  NOTHING,
  Order,
  PriceRange,
  Wishes,
  activeIn,
  choicesOf,
  currenciesOf,
  isActive,
  matching,
  onlyAvailable,
  priceRanges,
  without,
} from './wishes';

type ListFacet = 'brands' | 'sizes' | 'types' | 'grades' | 'availabilities';

const listed = (names: object) => (a: string, b: string) =>
  Object.keys(names).indexOf(a) - Object.keys(names).indexOf(b);

/** Everything visitors can ask for, as buttons with the number of cymbals behind each. */
@Component({
  selector: 'cv-filter-bar',
  imports: [LocalNumberPipe, NgTemplateOutlet, OrderButtons, TranslatePipe],
  templateUrl: './filter-bar.html',
  styleUrl: './filter-bar.scss',
  host: {
    '(click)': 'closeOutside($event)',
    '(keydown.escape)': 'keepInSheet($event)',
  },
})
export class FilterBar {
  protected readonly narrow = signal(false);

  readonly all = input.required<readonly Exhibit[]>();
  readonly wishes = input.required<Wishes>();
  readonly order = input.required<Order>();
  /** How many cymbals fit right now. */
  readonly found = input.required<number>();
  readonly changed = output<Partial<Wishes>>();
  readonly sorted = output<Order>();

  /** On a phone, so that the cymbals are in sight soon. */
  private readonly sheet = viewChild<ElementRef<HTMLDialogElement>>('sheet');

  protected readonly groups = computed(() => {
    const [all, wishes] = [this.all(), this.wishes()];
    const group = <T extends string | number>(
      facet: ListFacet,
      title: string,
      choices: Choice<T>[],
      name: (value: T) => string,
    ) => ({
      facet,
      title,
      choices: choices.map((each) => ({ ...each, name: name(each.value) })),
    });
    const groups = [
      group(
        'brands',
        t('Brand'),
        choicesOf(
          all,
          wishes,
          'brands',
          (one) => one.manufacturer,
          (a, b) => a.localeCompare(b),
        ),
        (brand) => brand,
      ),
      group(
        'sizes',
        t('Size'),
        choicesOf(
          all,
          wishes,
          'sizes',
          (one) => one.diameterInches,
          (a, b) => a - b,
        ),
        inches,
      ),
      group(
        'types',
        t('Type'),
        choicesOf(all, wishes, 'types', (one) => one.type, listed(CYMBAL_TYPES)),
        (type) => CYMBAL_TYPES[type],
      ),
      group(
        'grades',
        t('Condition'),
        choicesOf(all, wishes, 'grades', (one) => one.grade, listed(GRADES)),
        (grade) => GRADES[grade],
      ),
      group(
        'availabilities',
        t('Availability'),
        choicesOf(all, wishes, 'availabilities', (one) => one.availability, listed(AVAILABILITIES)),
        (state) => AVAILABILITIES[state],
      ),
    ].filter((each) => each.choices.length);
    const always = ['brands', 'sizes', 'types'];
    return {
      first: groups.filter((each) => always.includes(each.facet)),
      more: groups.filter((each) => !always.includes(each.facet)),
    };
  });
  protected readonly moreInUse = computed(
    () =>
      isActive(this.wishes(), 'grades') ||
      // That one has its own switch, in sight.
      (isActive(this.wishes(), 'availabilities') && !this.available()),
  );
  protected readonly available = computed(() => onlyAvailable(this.wishes()));
  protected readonly anyAvailable = computed(() =>
    this.all().some((each) => each.availability === AVAILABLE),
  );
  /** What is set in the sheet, and can't be seen while it is closed. */
  protected readonly inUse = computed(
    () =>
      activeIn(this.wishes()).filter(
        (each) => each !== 'text' && !(each === 'availabilities' && this.available()),
      ).length + +(this.order() !== 'MIXED'),
  );
  protected readonly countOf = countOf;

  protected readonly currencies = computed(() => currenciesOf(this.all()));
  protected readonly currency = linkedSignal(
    () => this.wishes().price?.currency ?? this.currencies().at(0) ?? '',
  );
  protected readonly ranges = computed(() => {
    const others = matching(this.all(), without(this.wishes(), 'price'));
    const price = this.wishes().price;
    return priceRanges(this.all(), this.currency()).map((range) => ({
      ...range,
      name: this.describe(range),
      count: matching(others, { ...this.wishes(), price: { currency: this.currency(), ...range } })
        .length,
      chosen: !!price && price.min === range.min && price.max === range.max,
    }));
  });

  constructor() {
    const query = inject(DOCUMENT).defaultView?.matchMedia?.('(max-width: 52rem)');
    if (query) {
      const follow = () => this.narrow.set(query.matches);
      follow();
      query.addEventListener('change', follow);
      inject(DestroyRef).onDestroy(() => query.removeEventListener('change', follow));
    }
  }

  protected openSheet(): void {
    this.sheet()?.nativeElement.showModal();
  }

  protected closeSheet(): void {
    this.sheet()?.nativeElement.close();
  }

  /** A tap beside the sheet reaches the dialog itself, which the sheet fills. */
  protected closeOutside(event: Event): void {
    if (event.target === this.sheet()?.nativeElement) {
      this.closeSheet();
    }
  }

  /** Escape closes the sheet, and not also the column of the case behind it. */
  protected keepInSheet(event: Event): void {
    if (this.sheet()?.nativeElement.open) {
      event.stopPropagation();
    }
  }

  protected switchAvailable(): void {
    this.changed.emit({ availabilities: this.available() ? [] : [AVAILABLE] });
  }

  /** The words stay: they are in sight above. */
  protected clear(): void {
    this.changed.emit({ ...NOTHING, text: this.wishes().text });
  }

  protected toggle(facet: ListFacet, value: string | number): void {
    const before = this.wishes()[facet] as (string | number)[];
    this.changed.emit({
      [facet]: before.includes(value)
        ? before.filter((each) => each !== value)
        : [...before, value],
    });
  }

  protected type(event: Event): void {
    this.changed.emit({ text: (event.target as HTMLInputElement).value });
  }

  /** Amounts in another currency mean something else, so they don't stay. */
  protected chooseCurrency(event: Event): void {
    this.currency.set((event.target as HTMLSelectElement).value);
    if (this.wishes().price) {
      this.changed.emit({ price: null });
    }
  }

  protected limit(which: keyof PriceRange, event: Event): void {
    const written = (event.target as HTMLInputElement).value.trim();
    const amount = written && +written >= 0 ? +written : null;
    this.between({
      min: this.wishes().price?.min ?? null,
      max: this.wishes().price?.max ?? null,
      [which]: amount,
    });
  }

  protected between({ min, max }: PriceRange, chosen = false): void {
    this.changed.emit({
      price:
        chosen || (min === null && max === null) ? null : { currency: this.currency(), min, max },
    });
  }

  private describe({ min, max }: PriceRange): string {
    const money = (amount: number) => formatMoney({ amount, currency: this.currency() }, true);
    return min === null
      ? t('Up to {0}', money(max!))
      : max === null
        ? t('From {0}', money(min))
        : `${money(min)} – ${money(max)}`;
  }
}
