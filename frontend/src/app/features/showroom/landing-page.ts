import { httpResource } from '@angular/common/http';
import { Component, computed, inject } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { TranslatePipe } from '../../shared/i18n/i18n';
import { arrange } from './arrangement';
import { DisplayCase } from './display-case';
import { Exhibit, countOf } from './showroom.api';
import { ShopSounds } from './shop-sounds';
import { ShopCurrency, pricedIn } from './shop-currency';
import { OrderButtons } from './order-buttons';
import { Order, ShowroomVisit, activeIn, addressOfSearch, matching } from './wishes';

/** Where visitors arrive. Two ways in and nothing else: search, or open the case. */
@Component({
  selector: 'cv-landing-page',
  imports: [DisplayCase, OrderButtons, RouterLink, TranslatePipe],
  templateUrl: './landing-page.html',
  styleUrl: './landing-page.scss',
})
export class LandingPage {
  private readonly currency = inject(ShopCurrency);
  private readonly router = inject(Router);

  protected readonly visit = inject(ShowroomVisit);

  protected readonly describeError = describeError;
  protected readonly countOf = countOf;
  protected readonly exhibits = httpResource<Exhibit[]>(() => '/api/showroom/cymbals');
  private readonly all = computed(() =>
    (this.exhibits.hasValue() ? this.exhibits.value() : []).map((each) =>
      pricedIn(each, this.currency.code()),
    ),
  );
  /** Null while it isn't known. */
  protected readonly count = computed(() =>
    this.exhibits.hasValue() ? this.exhibits.value().length : null,
  );
  /** Closed, and there before anybody knows what is in it. */
  protected readonly contents = computed(() =>
    arrange(this.all(), this.visit.order(), this.visit.seed()),
  );
  protected readonly found = computed(
    () => new Set(matching(this.all(), this.visit.wishes()).map((each) => each.id)),
  );
  /** Left from before, in the same tab. */
  protected readonly searching = computed(() => activeIn(this.visit.wishes()).length > 0);

  constructor() {
    // Whoever comes back from a cymbal has put it down.
    inject(ShopSounds).hold(null);
  }

  protected sort(sort: Order): void {
    this.visit.remember(addressOfSearch(this.visit.wishes(), sort));
  }

  protected clear(): void {
    this.visit.remember({});
  }

  protected look(column: number): void {
    void this.router.navigate(['/catalogo/platillos'], {
      queryParams: { ...this.visit.search(), look: column + 1 },
    });
  }

  protected search(event: Event, text: string): void {
    event.preventDefault();
    void this.router.navigate(['/catalogo/platillos'], {
      queryParams: {
        ...addressOfSearch({ ...this.visit.wishes(), text: text.trim() }, this.visit.order()),
        view: 'grid',
      },
    });
  }
}
