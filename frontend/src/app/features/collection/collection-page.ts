import { httpResource } from '@angular/common/http';
import { Component, computed, inject, linkedSignal, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { ActivatedRoute, ParamMap, Params, Router, RouterLink } from '@angular/router';
import { debounceTime, skip } from 'rxjs';
import { describeError } from '../../core/api/problem';
import { CYMBAL_TYPES, CymbalSummary, GRADES, Manufacturer, Page, options } from './collection.api';
import { CymbalList } from './cymbal-list';
import { ScanButton } from '../ingestion/scan-button';
import { TranslatePipe } from '../../shared/i18n/i18n';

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
};
const NAMES = Object.keys(EVERYTHING) as (keyof Criteria)[];

/** Everything that the address says about the collection. */
interface View {
  criteria: Criteria;
  /** From 0. */
  page: number;
}

/** Whatever makes no sense in the address is left out. */
function viewFrom(params: ParamMap): View {
  const oneOf = (name: 'type' | 'grade' | 'status' | 'sort', known: string[]) => {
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
  imports: [TranslatePipe, CymbalList, ReactiveFormsModule, RouterLink, ScanButton],
  templateUrl: './collection-page.html',
  styleUrl: './collection-page.scss',
})
export class CollectionPage {
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  protected readonly types = options(CYMBAL_TYPES);
  protected readonly grades = options(GRADES);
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

  protected readonly results = httpResource<Page<CymbalSummary>>(() => ({
    url: '/api/cymbals',
    params: {
      ...Object.fromEntries(
        Object.entries(this.criteria()).filter(
          (entry): entry is [string, string | number] => entry[1] !== '' && entry[1] !== null,
        ),
      ),
      page: this.page(),
      size: PAGE_SIZE,
    },
  }));

  /** Keeps the previous results on screen while the next ones load. */
  protected readonly shown = linkedSignal<
    Page<CymbalSummary> | undefined,
    Page<CymbalSummary> | undefined
  >({
    source: () => (this.results.hasValue() ? this.results.value() : undefined),
    computation: (next, previous) => next ?? previous?.value,
  });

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

  protected turn(page: number): void {
    this.go({ criteria: this.criteria(), page }, true);
  }

  protected clear(): void {
    this.filters.reset();
  }
}
