import { httpResource } from '@angular/common/http';
import {
  Component,
  ElementRef,
  Injector,
  afterNextRender,
  afterRenderEffect,
  computed,
  effect,
  inject,
  signal,
  viewChildren,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, ParamMap, Params, Router, RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { CymbalRow, RowItem } from '../../shared/cymbal-row/cymbal-row';
import { Disc } from '../../shared/disc';
import { closeUpOf } from '../../shared/flight-case/case-geometry';
import { TranslatePipe, t } from '../../shared/i18n/i18n';
import { formatMoney } from '../../shared/money';
import { CYMBAL_TYPES, GRADES } from '../collection/collection.api';
import { arrange, sizesOf } from './arrangement';
import { AvailabilityBadge } from './availability-badge';
import { DisplayCase } from './display-case';
import { GiftFind } from './gift-find';
import { GIFTS, Gift, GiftClaim, LyingGift, giftPicture } from './gifts.api';
import { FilterBar } from './filter-bar';
import {
  AVAILABILITIES,
  Exhibit,
  captionOf,
  countOf,
  inches,
  nameOf,
  pictureOf,
  priceOf,
} from './showroom.api';
import {
  Facet,
  NOTHING,
  ORDERS,
  Order,
  ShowroomVisit,
  Wishes,
  activeIn,
  matching,
  orderFrom,
  paramsOf,
  sorted,
  wishesFrom,
  without,
} from './wishes';

const PER_PAGE = 24;
/** Marks what this page has written into the address itself. */
const OWN = 'catalog';

/** Everything that the address says about the catalog. */
interface View {
  wishes: Wishes;
  order: Order;
  grid: boolean;
  page: number;
  /** The display case and its column, both from 0. Not where a cymbal is really kept. */
  section: { box: number; column: number } | null;
  cymbal: string | null;
}

function viewFrom(params: ParamMap): View {
  const section = /^([12])-([1-8])$/.exec(params.get('look') ?? '');
  return {
    wishes: wishesFrom(params),
    order: orderFrom(params),
    grid: params.get('view') === 'grid',
    page: Math.max(0, Math.floor(Number(params.get('page')) || 1) - 1),
    section: section && { box: +section[1] - 1, column: +section[2] - 1 },
    cymbal: params.get('cymbal'),
  };
}

function addressOf(view: View): Params {
  return {
    ...paramsOf(view.wishes),
    ...(view.order === 'NEWEST' ? {} : { sort: view.order }),
    ...(view.grid ? { view: 'grid' } : {}),
    ...(view.grid && view.page ? { page: view.page + 1 } : {}),
    ...(view.section ? { look: `${view.section.box + 1}-${view.section.column + 1}` } : {}),
    ...(view.section && view.cymbal ? { cymbal: view.cymbal } : {}),
  };
}

/**
 * The catalog for visitors: in the two display cases, or as a grid. Both show the same search, and
 * the address knows all of it, so that it can be shared and the back button works.
 */
@Component({
  selector: 'cv-catalog-page',
  imports: [
    AvailabilityBadge,
    CymbalRow,
    Disc,
    DisplayCase,
    FilterBar,
    GiftFind,
    RouterLink,
    TranslatePipe,
  ],
  templateUrl: './catalog-page.html',
  styleUrls: ['../../shared/flight-case/stage.scss', './catalog-page.scss'],
  host: { '(document:keydown.escape)': 'leave()' },
})
export class CatalogPage {
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly injector = inject(Injector);
  private readonly host: ElementRef<HTMLElement> = inject(ElementRef);
  protected readonly visit = inject(ShowroomVisit);

  protected readonly describeError = describeError;
  protected readonly nameOf = nameOf;
  protected readonly captionOf = captionOf;
  protected readonly pictureOf = pictureOf;
  protected readonly priceOf = priceOf;
  protected readonly countOf = countOf;
  protected readonly closeUpOf = closeUpOf;
  protected readonly grades = GRADES;
  protected readonly orders = Object.entries(ORDERS).map(([value, label]) => ({ value, label }));

  protected readonly view = signal(viewFrom(this.route.snapshot.queryParamMap));
  protected readonly wishes = computed(() => this.view().wishes);

  protected readonly exhibits = httpResource<Exhibit[]>(() => '/api/showroom/cymbals');
  protected readonly all = computed(() => (this.exhibits.hasValue() ? this.exhibits.value() : []));
  /** On its own, so that not every step in the catalog asks for the gifts again. */
  private readonly inCases = computed(() => !this.view().grid);
  /** They only lie in the cases, not in the grid. Without an answer there are none. */
  private readonly giftsShown = httpResource<Gift[]>(() => (this.inCases() ? GIFTS : undefined));
  private readonly gifts = computed(() =>
    this.giftsShown.hasValue() ? this.giftsShown.value() : [],
  );
  protected readonly found = computed(() =>
    sorted(matching(this.all(), this.wishes()), this.view().order),
  );
  protected readonly foundIds = computed(() => new Set(this.found().map((each) => each.id)));

  protected readonly pages = computed(() => Math.ceil(this.found().length / PER_PAGE));
  protected readonly page = computed(() =>
    Math.max(0, Math.min(this.view().page, this.pages() - 1)),
  );
  protected readonly shown = computed(() =>
    this.found().slice(this.page() * PER_PAGE, (this.page() + 1) * PER_PAGE),
  );

  /** From the whole collection, so that nothing moves while somebody filters. */
  private readonly arrangement = computed(() => arrange(this.all()));
  protected readonly cases = computed(() =>
    this.arrangement().map((contents, box) => {
      const exhibits = contents.flatMap((each) => each?.exhibits ?? []);
      return {
        contents,
        gifts: this.gifts()
          .filter((each) => each.placement.displayCase === box + 1)
          .map((each): LyingGift => ({
            id: each.id,
            placement: each.placement,
            picture: giftPicture(each),
          })),
        count: exhibits.filter((each) => this.foundIds().has(each.id)).length,
        title: exhibits.length ? sizesOf(exhibits) : t('Empty case'),
      };
    }),
  );
  /** Follows a linked cymbal to wherever it stands now. */
  protected readonly section = computed(() => {
    const { section, cymbal } = this.view();
    if (!section) {
      return null;
    }
    const cases = this.arrangement();
    for (let box = 0; box < cases.length; box++) {
      const column = cases[box].findIndex((each) =>
        each?.exhibits.some((one) => one.id === cymbal),
      );
      if (column >= 0) {
        return { box, column };
      }
    }
    return cases[section.box][section.column] || this.giftsIn(section).length ? section : null;
  });
  protected readonly giftsHere = computed(() => {
    const at = this.section();
    return at ? this.giftsIn(at) : [];
  });
  protected readonly label = computed(() => {
    const at = this.section();
    return at ? (this.arrangement()[at.box][at.column]?.label ?? '') : '';
  });
  protected readonly row = computed(() => {
    const at = this.section();
    const exhibits = at ? (this.arrangement()[at.box][at.column]?.exhibits ?? []) : [];
    return exhibits.filter((each) => this.foundIds().has(each.id));
  });
  protected readonly current = computed(() =>
    Math.max(
      0,
      this.row().findIndex((each) => each.id === this.view().cymbal),
    ),
  );
  protected readonly chosen = computed(() => this.row().at(this.current()));
  protected readonly items = computed<RowItem[]>(() =>
    this.row().map((each) => ({
      id: each.id,
      name: nameOf(each),
      caption: [captionOf(each), priceOf(each)].filter(Boolean).join(' · '),
      diameterInches: each.diameterInches,
      picture: pictureOf(each),
      cutOut: each.cutOut,
    })),
  );
  private arrived = false;
  private readonly drawnCases = viewChildren(DisplayCase);

  protected readonly summary = computed(() => {
    const { text, brands, sizes, types, grades, availabilities, price } = this.wishes();
    const money = (amount: number) => formatMoney({ amount, currency: price!.currency }, true);
    return [
      text.trim() && `“${text.trim()}”`,
      ...brands,
      ...sizes.map(inches),
      ...types.map((each) => CYMBAL_TYPES[each]),
      ...grades.map((each) => GRADES[each]),
      ...availabilities.map((each) => AVAILABILITIES[each]),
      price &&
        (price.min === null
          ? t('Up to {0}', money(price.max!))
          : price.max === null
            ? t('From {0}', money(price.min))
            : `${money(price.min)} – ${money(price.max)}`),
    ].filter((each): each is string => !!each);
  });
  /** When nothing fits: which single wish stands in the way, and what there would be without it. */
  protected readonly ways = computed(() => {
    if (this.found().length) {
      return [];
    }
    const names: Record<Facet, string> = {
      text: t('Without the words'),
      brands: t('Any brand'),
      sizes: t('Any size'),
      types: t('Any type'),
      grades: t('Any condition'),
      availabilities: t('Any availability'),
      price: t('Any price'),
    };
    return activeIn(this.wishes())
      .map((facet) => ({
        facet,
        name: names[facet],
        count: matching(this.all(), without(this.wishes(), facet)).length,
      }))
      .filter((each) => each.count);
  });

  private giftsIn({ box, column }: { box: number; column: number }): Gift[] {
    return this.gifts().filter(
      ({ placement }) => placement.displayCase === box + 1 && placement.column === column + 1,
    );
  }

  protected keep(gift: Gift, claim: GiftClaim): void {
    this.giftsShown.update((all) =>
      all?.map((each) => (each.id === gift.id ? { ...each, claim } : each)),
    );
  }

  protected forget(gift: Gift): void {
    this.giftsShown.update((all) => all?.filter((each) => each.id !== gift.id));
  }

  constructor() {
    // Who searches or follows a link into a case wants to see what is in it.
    effect(() => {
      const inside = this.section();
      if (activeIn(this.wishes()).length) {
        this.visit.open(0, 1);
      } else if (inside) {
        this.visit.open(inside.box);
      }
    });
    // From the first page straight into a column.
    afterRenderEffect(() => {
      if (!this.arrived && this.exhibits.hasValue()) {
        this.arrived = true;
        if (this.section()) {
          this.showInside();
        }
      }
    });
    this.visit.catalog.set(addressOf(this.view()));
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe((params) => {
      // While somebody types, an earlier answer of the router must not bring back old letters.
      if (this.router.currentNavigation()?.extras.info !== OWN) {
        this.view.set(viewFrom(params));
        this.visit.catalog.set(addressOf(this.view()));
      }
    });
  }

  /** Steps that the back button should undo are kept in the history, filters are not. */
  private go(change: Partial<View>, step = false): void {
    this.view.update((before) => ({ ...before, ...change }));
    const queryParams = addressOf(this.view());
    this.visit.catalog.set(queryParams);
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams,
      replaceUrl: !step,
      scroll: 'manual',
      info: OWN,
    });
  }

  protected wish(change: Partial<Wishes>): void {
    this.go({ wishes: { ...this.wishes(), ...change }, page: 0 });
  }

  protected drop(facet: Facet): void {
    this.wish({ [facet]: NOTHING[facet] });
  }

  protected clear(): void {
    this.go({ wishes: NOTHING, order: 'NEWEST', page: 0 });
  }

  protected show(grid: boolean): void {
    if (grid !== this.view().grid) {
      this.go({ grid, page: 0, section: null, cymbal: null }, true);
    }
  }

  protected sort(event: Event): void {
    this.go({ order: (event.target as HTMLSelectElement).value as Order, page: 0 });
  }

  protected turn(page: number): void {
    this.go({ page }, true);
    window.scrollTo({ top: 0 });
  }

  protected enter(box: number, column: number): void {
    this.go({ section: { box, column }, cymbal: null }, true);
    afterNextRender(() => this.showInside(), { injector: this.injector });
  }

  private showInside(): void {
    this.host.nativeElement.querySelector('.case.inside')?.scrollIntoView({
      behavior: matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth',
    });
  }

  protected look(index: number): void {
    this.go({ cymbal: this.row()[index].id });
  }

  protected leave(): void {
    const at = this.section();
    if (!at || this.view().grid) {
      return;
    }
    this.go({ section: null, cymbal: null });
    afterNextRender(() => this.drawnCases()[at.box]?.focus(at.column), {
      injector: this.injector,
    });
  }

  protected open(id: string): void {
    void this.router.navigate(['/explore', id]);
  }
}
