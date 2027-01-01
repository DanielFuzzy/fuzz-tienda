import { httpResource } from '@angular/common/http';
import {
  Component,
  DestroyRef,
  ElementRef,
  Injector,
  afterNextRender,
  afterRenderEffect,
  computed,
  effect,
  inject,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { skip } from 'rxjs';
import { ActivatedRoute, ParamMap, Params, Router, RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { CymbalRow, RowItem } from '../../shared/cymbal-row/cymbal-row';
import { Disc } from '../../shared/disc';
import { closeUpOf } from '../../shared/flight-case/case-geometry';
import { TranslatePipe, t } from '../../shared/i18n/i18n';
import { formatMoney } from '../../shared/money';
import { CYMBAL_TYPES, GRADES } from '../collection/collection.api';
import { arrange } from './arrangement';
import { AvailabilityBadge } from './availability-badge';
import { CartButton } from './cart-button';
import { DisplayCase } from './display-case';
import { FavoriteButton } from './favorite-button';
import { GiftFind } from './gift-find';
import { GIFTS, Gift, GiftClaim, LyingGift, giftPicture } from './gifts.api';
import { FilterBar } from './filter-bar';
import { ShopSounds } from './shop-sounds';
import { ShopCurrency, pricedIn } from './shop-currency';
import { OrderButtons } from './order-buttons';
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
  Order,
  ShowroomVisit,
  Wishes,
  activeIn,
  addressOfSearch,
  availableFirst,
  matching,
  orderFrom,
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
  /** A column of the display case, from 0. Not where a cymbal is really kept. */
  section: number | null;
  cymbal: string | null;
}

function viewFrom(params: ParamMap): View {
  // Older links also name one of two cases.
  const section = /^(?:[12]-)?([1-8])$/.exec(params.get('look') ?? '');
  return {
    wishes: wishesFrom(params),
    order: orderFrom(params),
    grid: params.get('view') === 'grid',
    page: Math.max(0, Math.floor(Number(params.get('page')) || 1) - 1),
    section: section && +section[1] - 1,
    cymbal: params.get('cymbal'),
  };
}

function addressOf(view: View): Params {
  return {
    ...addressOfSearch(view.wishes, view.order),
    ...(view.grid ? { view: 'grid' } : {}),
    ...(view.grid && view.page ? { page: view.page + 1 } : {}),
    ...(view.section !== null ? { look: view.section + 1 } : {}),
    ...(view.section !== null && view.cymbal ? { cymbal: view.cymbal } : {}),
  };
}

/**
 * The catalog for visitors: in the display case, or as a grid. Both show the same search, and
 * the address knows all of it, so that it can be shared and the back button works.
 */
@Component({
  selector: 'cv-catalog-page',
  imports: [
    AvailabilityBadge,
    CartButton,
    CymbalRow,
    Disc,
    DisplayCase,
    FavoriteButton,
    FilterBar,
    GiftFind,
    OrderButtons,
    RouterLink,
    TranslatePipe,
  ],
  templateUrl: './catalog-page.html',
  styleUrls: ['../../shared/flight-case/stage.scss', './catalog-page.scss'],
  host: { '(document:keydown.escape)': 'leave()' },
})
export class CatalogPage {
  private readonly currency = inject(ShopCurrency);
  private readonly sounds = inject(ShopSounds);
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

  protected readonly view = signal(viewFrom(this.route.snapshot.queryParamMap));
  protected readonly wishes = computed(() => this.view().wishes);

  protected readonly exhibits = httpResource<Exhibit[]>(() => '/api/showroom/cymbals');
  protected readonly all = computed(() =>
    (this.exhibits.hasValue() ? this.exhibits.value() : []).map((each) =>
      pricedIn(each, this.currency.code()),
    ),
  );
  /** On its own, so that not every step in the catalog asks for the gifts again. */
  private readonly inCases = computed(() => !this.view().grid);
  /** They only lie in the cases, not in the grid. Without an answer there are none. */
  private readonly giftsShown = httpResource<Gift[]>(() => (this.inCases() ? GIFTS : undefined));
  private readonly gifts = computed(() =>
    this.giftsShown.hasValue() ? this.giftsShown.value() : [],
  );
  protected readonly found = computed(() => {
    const { order, grid } = this.view();
    const found = sorted(matching(this.all(), this.wishes()), order, this.visit.seed());
    // Mixed means no order was asked for, and who looks through the grid mostly wants to buy.
    return grid && order === 'MIXED' ? availableFirst(found) : found;
  });
  protected readonly foundIds = computed(() => new Set(this.found().map((each) => each.id)));

  protected readonly pages = computed(() => Math.ceil(this.found().length / PER_PAGE));
  protected readonly page = computed(() =>
    Math.max(0, Math.min(this.view().page, this.pages() - 1)),
  );
  protected readonly shown = computed(() =>
    this.found().slice(this.page() * PER_PAGE, (this.page() + 1) * PER_PAGE),
  );

  /** From the whole collection, so that nothing moves while somebody filters. */
  protected readonly contents = computed(() =>
    arrange(this.all(), this.view().order, this.visit.seed()),
  );
  protected readonly lying = computed(() =>
    this.gifts().map((each): LyingGift => ({
      id: each.id,
      placement: each.placement,
      picture: giftPicture(each),
    })),
  );
  /** Follows a linked cymbal to wherever it stands now. */
  protected readonly section = computed(() => {
    const { section, cymbal } = this.view();
    if (section === null) {
      return null;
    }
    const contents = this.contents();
    const its = contents.findIndex((each) => each?.exhibits.some((one) => one.id === cymbal));
    const column = its >= 0 ? its : section;
    return contents[column] || this.giftsIn(column).length ? column : null;
  });
  protected readonly giftsHere = computed(() => {
    const at = this.section();
    return at === null ? [] : this.giftsIn(at);
  });
  protected readonly label = computed(() => {
    const at = this.section();
    const section = at === null ? null : this.contents()[at];
    return section ? section.label || t('Mixed cymbals') : t('An empty column');
  });
  protected readonly row = computed(() => {
    const at = this.section();
    const exhibits = at === null ? [] : (this.contents()[at]?.exhibits ?? []);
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
  private destroyed = false;
  private readonly drawnCase = viewChild(DisplayCase);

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

  private giftsIn(column: number): Gift[] {
    return this.gifts().filter(({ placement }) => placement.column === column + 1);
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
    inject(DestroyRef).onDestroy(() => (this.destroyed = true));
    // Who searches or follows a link into the case wants to see what is in it.
    effect(() => {
      if (activeIn(this.wishes()).length || this.section() !== null) {
        this.visit.open();
      }
    });
    // Limits in the old currency would no longer fit what is shown.
    let before = this.currency.code();
    effect(() => {
      const code = this.currency.code();
      if (code !== before) {
        before = code;
        if (untracked(this.wishes).price) {
          untracked(() => this.drop('price'));
        }
      }
    });
    // The cymbal at the front of the row is the one in the hand.
    effect(() => {
      if (this.exhibits.hasValue()) {
        this.sounds.hold(this.section() === null ? null : (this.row()[this.current()] ?? null));
      }
    });
    // From the first page straight into a column.
    afterRenderEffect(() => {
      if (!this.arrived && this.exhibits.hasValue()) {
        this.arrived = true;
        if (this.section() !== null) {
          this.showInside();
        }
      }
    });
    const address = this.route.snapshot.queryParamMap;
    if (!address.keys.length && Object.keys(this.visit.catalog()).length) {
      // The address says nothing, so what was searched before in this tab still holds.
      this.go({ wishes: this.visit.wishes(), order: this.visit.order() });
    }
    this.visit.remember(addressOf(this.view()));
    this.route.queryParamMap.pipe(skip(1), takeUntilDestroyed()).subscribe((params) => {
      // While somebody types, an earlier answer of the router must not bring back old letters.
      if (this.router.currentNavigation()?.extras.info !== OWN) {
        this.view.set(viewFrom(params));
        this.visit.remember(addressOf(this.view()));
      }
    });
  }

  /** Steps that the back button should undo are kept in the history, filters are not. */
  private go(change: Partial<View>, step = false): void {
    this.view.update((before) => ({ ...before, ...change }));
    const queryParams = addressOf(this.view());
    this.visit.remember(queryParams);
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
    this.go({ wishes: NOTHING, page: 0 });
  }

  protected show(grid: boolean): void {
    if (grid !== this.view().grid) {
      this.go({ grid, page: 0, section: null, cymbal: null }, true);
    }
  }

  protected sort(order: Order): void {
    // The columns hold others then.
    this.go({ order, page: 0, section: null, cymbal: null });
  }

  /** Takes the visitor back to the start, where the case is closed and nothing is searched. */
  protected close(): void {
    this.go({ section: null, cymbal: null });
    this.visit.close(() => {
      if (!this.destroyed) {
        void this.router.navigate(['/catalogo']);
      }
    });
  }

  protected turn(page: number): void {
    this.go({ page }, true);
    window.scrollTo({ top: 0 });
  }

  protected enter(section: number): void {
    this.go({ section, cymbal: null }, true);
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
    if (at === null || this.view().grid) {
      return;
    }
    this.go({ section: null, cymbal: null });
    afterNextRender(() => this.drawnCase()?.focus(at), {
      injector: this.injector,
    });
  }

  protected open(id: string): void {
    void this.router.navigate(['/catalogo', id]);
  }
}
