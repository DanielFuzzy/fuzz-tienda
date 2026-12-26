import { httpResource } from '@angular/common/http';
import { Component, computed, inject, input, linkedSignal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { CymbalRow, RowItem } from '../../shared/cymbal-row/cymbal-row';
import { Disc } from '../../shared/disc';
import { LocalDatePipe, LocalNumberPipe, Phrase, TranslatePipe } from '../../shared/i18n/i18n';
import { formatMoney } from '../../shared/money';
import { CYMBAL_TYPES, GRADES } from '../collection/collection.api';
import { AvailabilityBadge } from './availability-badge';
import {
  AVAILABILITIES,
  Exhibit,
  Order,
  ShowroomVisit,
  Wishes,
  captionOf,
  describeArrival,
  nameOf,
  pictureOf,
  search,
} from './showroom.api';

const PER_PAGE = 24;

const used = <T extends string>(names: Record<T, string>, values: (T | null)[]) =>
  (Object.keys(names) as T[]).filter((each) => values.includes(each));

/**
 * The whole collection for visitors: to look through like in a case, or as a list. The rows are
 * made of brands. They have nothing to do with where the owner keeps the cymbals.
 */
@Component({
  selector: 'cv-showroom-page',
  imports: [
    AvailabilityBadge,
    CymbalRow,
    Disc,
    LocalDatePipe,
    LocalNumberPipe,
    RouterLink,
    TranslatePipe,
  ],
  templateUrl: './showroom-page.html',
  styleUrl: './showroom-page.scss',
})
export class ShowroomPage {
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  protected readonly visit = inject(ShowroomVisit);

  /** Query parameter: "list" for the plain list. */
  readonly view = input<string>();

  protected readonly describeError = describeError;
  protected readonly formatMoney = formatMoney;
  protected readonly describeArrival = describeArrival;
  protected readonly nameOf = nameOf;
  protected readonly captionOf = captionOf;
  protected readonly pictureOf = pictureOf;
  protected readonly types = CYMBAL_TYPES;
  protected readonly grades = GRADES;
  protected readonly availabilities = AVAILABILITIES;
  protected readonly orders: { value: Order; label: Phrase }[] = [
    { value: 'NAME', label: 'Name' },
    { value: 'AVAILABLE', label: 'Available first' },
    { value: 'LARGEST', label: 'Largest first' },
    { value: 'SMALLEST', label: 'Smallest first' },
  ];

  protected readonly exhibits = httpResource<Exhibit[]>(() => '/api/showroom/cymbals');
  protected readonly list = linkedSignal(() => this.view() === 'list');
  protected readonly all = computed(() => (this.exhibits.hasValue() ? this.exhibits.value() : []));

  /** Only what would find something. */
  protected readonly choices = computed(() => {
    const all = this.all();
    return {
      brands: [...new Set(all.map((each) => each.manufacturer))].sort(),
      types: used(
        CYMBAL_TYPES,
        all.map((each) => each.type),
      ),
      inches: [...new Set(all.map((each) => each.diameterInches))].sort((a, b) => a - b),
      grades: used(
        GRADES,
        all.map((each) => each.grade),
      ),
      availabilities: used(
        AVAILABILITIES,
        all.map((each) => each.availability),
      ),
    };
  });

  protected readonly found = computed(() =>
    search(this.all(), this.visit.wishes(), this.list() ? this.visit.order() : 'SMALLEST'),
  );
  protected readonly pages = computed(() => Math.ceil(this.found().length / PER_PAGE));
  protected readonly page = computed(() =>
    Math.max(0, Math.min(this.visit.page(), this.pages() - 1)),
  );
  protected readonly shown = computed(() =>
    this.found().slice(this.page() * PER_PAGE, (this.page() + 1) * PER_PAGE),
  );

  protected readonly rows = computed(() =>
    this.choices()
      .brands.map((brand) => ({
        brand,
        exhibits: this.found().filter((each) => each.manufacturer === brand),
      }))
      .filter((each) => each.exhibits.length),
  );
  protected readonly row = computed(
    () => this.rows().find((each) => each.brand === this.visit.brand()) ?? this.rows().at(0),
  );
  protected readonly current = computed(() =>
    Math.max(0, this.row()?.exhibits.findIndex((each) => each.id === this.visit.cymbal()) ?? 0),
  );
  protected readonly chosen = computed(() => this.row()?.exhibits[this.current()]);
  protected readonly items = computed<RowItem[]>(
    () =>
      this.row()?.exhibits.map((each) => ({
        id: each.id,
        name: nameOf(each),
        caption: captionOf(each),
        diameterInches: each.diameterInches,
        picture: pictureOf(each),
        cutOut: each.cutOut,
      })) ?? [],
  );

  protected show(list: boolean): void {
    this.list.set(list);
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { view: list ? 'list' : null },
      replaceUrl: true,
      scroll: 'manual',
    });
  }

  protected wish(which: keyof Wishes, event: Event): void {
    this.visit.wish({ [which]: (event.target as HTMLInputElement).value });
  }

  protected sort(event: Event): void {
    this.visit.order.set((event.target as HTMLSelectElement).value as Order);
    this.visit.page.set(0);
  }

  protected choose(brand: string): void {
    this.visit.brand.set(brand);
    this.visit.cymbal.set(null);
  }

  protected open(id: string): void {
    void this.router.navigate(['/explore', id]);
  }
}
