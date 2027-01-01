import { HttpClient, httpResource } from '@angular/common/http';
import { Component, computed, inject, linkedSignal, resource, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { ActivatedRoute, ParamMap, Params, Router, RouterLink } from '@angular/router';
import { debounceTime, firstValueFrom, skip } from 'rxjs';
import { describeError } from '../../core/api/problem';
import { CYMBAL_TYPES, CymbalSummary, GRADES, Manufacturer, Page, options } from './collection.api';
import { CymbalTable } from './cymbal-table';
import { SELLING_OVERVIEW, SELLING_STATES, Selling, placesOf } from './selling';
import { QrApi } from '../qr/qr.api';
import { Drawers } from '../storage/drawers/drawers.api';
import { StorageUnit } from '../storage/storage.api';
import { ScanButton } from '../ingestion/scan-button';
import { TranslatePipe, labels, t } from '../../shared/i18n/i18n';

const PAGE_SIZE = 24;
/** Marks what this page has written into the address itself. */
const OWN = 'collection';

interface Criteria {
  q: string;
  manufacturerId: string;
  type: string;
  grade: string;
  minDiameter: number | null;
  maxDiameter: number | null;
  status: string;
  sort: string;
  sale: string;
  place: string;
}

const EVERYTHING: Criteria = {
  q: '',
  manufacturerId: '',
  type: '',
  grade: '',
  minDiameter: null,
  maxDiameter: null,
  status: 'IN_COLLECTION',
  sort: 'NEWEST',
  sale: '',
  place: '',
};
/** Other modules know these, so the collection itself can't search for them. */
const OUTSIDE = ['sale', 'place'] as const;
/** The server gives no more at once. */
const MOST = 100;
const NO_PRICE = 'NO_PRICE';
const PLACES = labels({ CASES: 'In the cases', OTHER: 'In other storage', NONE: 'No place' });

const NAMES = Object.keys(EVERYTHING) as (keyof Criteria)[];

/** Everything that the address says about the collection. */
interface View {
  criteria: Criteria;
  /** From 0. */
  page: number;
}

/** Whatever makes no sense in the address is left out. */
function viewFrom(params: ParamMap): View {
  const oneOf = (
    name: 'type' | 'grade' | 'status' | 'sort' | 'sale' | 'place',
    known: string[],
  ) => {
    const value = params.get(name) ?? '';
    return known.includes(value) ? value : EVERYTHING[name];
  };
  const size = (name: string) => {
    const value = Number(params.get(name));
    return value > 0 && Number.isFinite(value) ? value : null;
  };
  const manufacturer = params.get('manufacturerId') ?? '';
  const page = Math.floor(Number(params.get('page')));
  return {
    criteria: {
      q: params.get('q') ?? '',
      manufacturerId: /^[0-9a-f-]{36}$/i.test(manufacturer) ? manufacturer : '',
      type: oneOf('type', Object.keys(CYMBAL_TYPES)),
      grade: oneOf('grade', Object.keys(GRADES)),
      minDiameter: size('minDiameter'),
      maxDiameter: size('maxDiameter'),
      status: oneOf('status', ['IN_COLLECTION', 'ARCHIVED']),
      sort: oneOf('sort', ['NEWEST', 'NAME', 'DIAMETER']),
      sale: oneOf('sale', [...Object.keys(SELLING_STATES), NO_PRICE]),
      place: oneOf('place', Object.keys(PLACES)),
    },
    page: page > 1 && Number.isSafeInteger(page) ? page - 1 : 0,
  };
}

function addressOf({ criteria, page }: View): Params {
  const chosen = NAMES.filter((name) => criteria[name] !== EVERYTHING[name]);
  return {
    ...Object.fromEntries(chosen.map((name) => [name, criteria[name]])),
    ...(page ? { page: page + 1 } : {}),
  };
}

/** The address knows the filters and the page, so that the back button brings them back. */
@Component({
  selector: 'cv-collection-page',
  imports: [TranslatePipe, CymbalTable, ReactiveFormsModule, RouterLink, ScanButton],
  templateUrl: './collection-page.html',
  styleUrl: './collection-page.scss',
})
export class CollectionPage {
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly http = inject(HttpClient);
  private readonly labels = inject(QrApi);

  protected readonly types = options(CYMBAL_TYPES);
  protected readonly grades = options(GRADES);
  protected readonly sales = options(SELLING_STATES);
  protected readonly placeKinds = options(PLACES);
  protected readonly noPrice = NO_PRICE;
  protected readonly describeError = describeError;

  protected readonly filters = new FormGroup({
    q: new FormControl('', { nonNullable: true }),
    manufacturerId: new FormControl('', { nonNullable: true }),
    type: new FormControl('', { nonNullable: true }),
    grade: new FormControl('', { nonNullable: true }),
    minDiameter: new FormControl<number | null>(null),
    maxDiameter: new FormControl<number | null>(null),
    status: new FormControl('IN_COLLECTION', { nonNullable: true }),
    sort: new FormControl('NEWEST', { nonNullable: true }),
    sale: new FormControl('', { nonNullable: true }),
    place: new FormControl('', { nonNullable: true }),
  });

  private readonly view = signal(viewFrom(this.route.snapshot.queryParamMap));
  private readonly criteria = computed(() => this.view().criteria);
  protected readonly page = computed(() => this.view().page);

  protected readonly filtered = computed(() =>
    NAMES.some((name) => name !== 'sort' && this.criteria()[name] !== EVERYTHING[name]),
  );

  protected readonly manufacturers = httpResource<Manufacturer[]>(() => '/api/manufacturers', {
    defaultValue: [],
  });

  private readonly overview = httpResource<Selling[]>(() => SELLING_OVERVIEW);
  protected readonly selling = computed(
    () =>
      new Map(
        this.overview.hasValue() ? this.overview.value().map((each) => [each.cymbalId, each]) : [],
      ),
  );
  private readonly drawers = httpResource<Drawers>(() => '/api/storage/drawers');
  private readonly units = httpResource<StorageUnit[]>(() => '/api/storage/units');
  protected readonly places = computed(() =>
    this.drawers.hasValue() && this.units.hasValue()
      ? placesOf(this.drawers.value(), this.units.value())
      : null,
  );

  /** What the collection itself can answer. */
  private readonly asked = computed(
    () =>
      Object.fromEntries(
        NAMES.filter((name) => !OUTSIDE.some((each) => each === name))
          .map((name) => [name, this.criteria()[name]] as const)
          .filter(([, value]) => value !== '' && value !== null),
      ) as Record<string, string | number>,
    { equal: (a, b) => JSON.stringify(a) === JSON.stringify(b) },
  );
  private readonly outside = computed(() => OUTSIDE.some((name) => this.criteria()[name]));

  private readonly onePage = httpResource<Page<CymbalSummary>>(() =>
    this.outside()
      ? undefined
      : {
          url: '/api/cymbals',
          params: { ...this.asked(), page: this.page(), size: PAGE_SIZE },
        },
  );
  /** All that match the rest, to look through them here. */
  private readonly every = resource({
    params: () => (this.outside() ? this.asked() : undefined),
    loader: ({ params }) => this.all(params),
  });
  protected readonly failure = computed(() =>
    this.outside()
      ? (this.every.error() ?? this.overview.error() ?? this.drawers.error() ?? this.units.error())
      : this.onePage.error(),
  );

  private readonly found = computed((): Page<CymbalSummary> | undefined => {
    if (!this.outside()) {
      return this.onePage.hasValue() ? this.onePage.value() : undefined;
    }
    const places = this.places();
    if (!this.every.hasValue() || !this.overview.hasValue() || !places) {
      return undefined;
    }
    const { sale, place } = this.criteria();
    const fits = this.every.value().filter(({ id }) => {
      const its = this.selling().get(id);
      return (
        (!sale || (sale === NO_PRICE ? !!its && !its.price : its?.availability === sale)) &&
        (!place || (places.get(id)?.kind ?? 'NONE') === place)
      );
    });
    const start = this.page() * PAGE_SIZE;
    return {
      items: fits.slice(start, start + PAGE_SIZE),
      total: fits.length,
      page: this.page(),
      size: PAGE_SIZE,
    };
  });

  /** Keeps the previous results on screen while the next ones load. */
  protected readonly shown = linkedSignal<
    Page<CymbalSummary> | undefined,
    Page<CymbalSummary> | undefined
  >({
    source: () => this.found(),
    computation: (next, previous) => next ?? previous?.value,
  });

  /** Stays from page to page, so that a few can be picked from each. */
  protected readonly chosen = signal<ReadonlySet<string>>(new Set());
  protected readonly none: ReadonlySet<string> = new Set();
  protected readonly busy = signal(false);
  protected readonly problem = signal<string | null>(null);

  protected readonly pageCount = computed(() => Math.ceil((this.shown()?.total ?? 0) / PAGE_SIZE));
  /** On phones they are folded away, but never while one of them is at work. */
  protected readonly filtersOpen = signal(
    NAMES.some((name) => name !== 'q' && this.criteria()[name] !== EVERYTHING[name]),
  );

  constructor() {
    this.filters.setValue(this.criteria());
    this.filters.valueChanges.pipe(debounceTime(250), takeUntilDestroyed()).subscribe(() => {
      const criteria = this.filters.getRawValue();
      if (NAMES.some((name) => criteria[name] !== this.criteria()[name])) {
        // Other criteria start at their first page.
        this.go({ criteria, page: 0 });
      }
    });
    this.route.queryParamMap.pipe(skip(1), takeUntilDestroyed()).subscribe((params) => {
      // While somebody types, an earlier answer of the router must not bring back old letters.
      if (this.router.currentNavigation()?.extras.info !== OWN) {
        this.view.set(viewFrom(params));
        this.filters.setValue(this.criteria(), { emitEvent: false });
      }
    });
  }

  /** The back button undoes a change of page, but not every letter of a search. */
  private go(view: View, step = false): void {
    this.view.set(view);
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: addressOf(view),
      replaceUrl: !step,
      scroll: 'manual',
      info: OWN,
    });
  }

  private async all(criteria: Record<string, string | number>): Promise<CymbalSummary[]> {
    const found: CymbalSummary[] = [];
    for (let page = 0; ; page++) {
      const params = { ...criteria, page, size: MOST };
      const next = await firstValueFrom(
        this.http.get<Page<CymbalSummary>>('/api/cymbals', { params }),
      );
      found.push(...next.items);
      if (found.length >= next.total || !next.items.length) {
        return found;
      }
    }
  }

  protected tryAgain(): void {
    for (const each of [this.onePage, this.every, this.overview, this.drawers, this.units]) {
      if (each.error()) {
        each.reload();
      }
    }
  }

  /** Those without a label get one. Preprinted ones are on their cymbals already. */
  protected async printLabels(): Promise<void> {
    this.busy.set(true);
    this.problem.set(null);
    try {
      const ids: string[] = [];
      for (const cymbal of this.chosen()) {
        const label =
          (await this.labels.labelOf(cymbal)) ?? (await this.labels.generateFor(cymbal, null));
        if (label.origin === 'GENERATED') {
          ids.push(label.id);
        }
      }
      if (ids.length) {
        await this.router.navigate(['/qr/print'], { queryParams: { ids: ids.join(',') } });
      } else {
        this.problem.set(t('All of them have a preprinted label.'));
      }
    } catch (error) {
      this.problem.set(describeError(error));
    } finally {
      this.busy.set(false);
    }
  }

  protected turn(page: number): void {
    this.go({ criteria: this.criteria(), page }, true);
  }

  protected clear(): void {
    this.filters.reset();
  }
}
