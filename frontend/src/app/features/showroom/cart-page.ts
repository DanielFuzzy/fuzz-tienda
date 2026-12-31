import { httpResource } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { TranslatePipe } from '../../shared/i18n/i18n';
import { formatMoney } from '../../shared/money';
import { AvailabilityBadge } from './availability-badge';
import { Exhibit, captionOf, countOf, nameOf, pictureOf, priceOf } from './showroom.api';
import { ShopCurrency, pricedIn } from './shop-currency';
import { REASONS, ShopLists } from './shop-lists';

/**
 * What a person means to buy. Paying is not built yet: the checkout button only says so. Only what
 * can still be bought counts towards the total.
 */
@Component({
  selector: 'cv-cart-page',
  imports: [AvailabilityBadge, RouterLink, TranslatePipe],
  template: `
    <p>
      <a routerLink="/catalogo/platillos">← {{ 'Back to the collection' | t }}</a>
    </p>
    <div class="page-head">
      <h1>{{ 'My cart' | t }}</h1>
    </div>
    @if (lists.signedIn() === false) {
      <div class="empty notice">
        <p>{{ 'Sign in to put cymbals in your cart.' | t }}</p>
        <a
          class="button primary"
          routerLink="/login"
          [queryParams]="{ returnTo: '/catalogo/carrito', para: reason }"
          >{{ 'Sign in' | t }}</a
        >
      </div>
    } @else if (exhibits.error(); as problem) {
      <p class="notice error" role="alert">{{ describeError(problem) }}</p>
    } @else if (lists.signedIn() === null || !exhibits.hasValue()) {
      <p class="muted" role="status">{{ 'Loading…' | t }}</p>
    } @else if (!entries().length) {
      <div class="empty notice">
        <p>{{ 'Your cart is empty.' | t }}</p>
        <a class="button" routerLink="/catalogo/platillos">{{ 'Go to the collection' | t }}</a>
      </div>
    } @else {
      @if (lists.error()) {
        <p class="notice error" role="alert">{{ 'Something went wrong. Try again.' | t }}</p>
      }
      <div class="cart">
        <ul class="items">
          @for (entry of entries(); track entry.id) {
            @if (entry.exhibit; as one) {
              <li>
                <a class="picture" [routerLink]="['/catalogo', one.id]" tabindex="-1">
                  @if (pictureOf(one); as picture) {
                    <img [class.photo]="!one.cutOut" [src]="picture" alt="" loading="lazy" />
                  }
                </a>
                <div class="about">
                  <a [routerLink]="['/catalogo', one.id]">{{ nameOf(one) }}</a>
                  <p class="muted">{{ captionOf(one) }}</p>
                  @if (one.availability !== 'AVAILABLE_FOR_PURCHASE') {
                    <cv-availability-badge [availability]="one.availability" />
                    <p class="muted small">{{ 'It can no longer be bought.' | t }}</p>
                  }
                </div>
                <div class="side">
                  @if (one.availability === 'AVAILABLE_FOR_PURCHASE' && priceOf(one); as price) {
                    <strong>{{ price }}</strong>
                  }
                  <button
                    type="button"
                    class="text-button"
                    [attr.aria-label]="'Remove {0} from the cart' | t: nameOf(one)"
                    [disabled]="lists.isBusy('cart', one.id)"
                    (click)="lists.remove('cart', one.id)"
                  >
                    {{ 'Remove' | t }}
                  </button>
                </div>
              </li>
            } @else {
              <li class="gone">
                <p class="muted">{{ 'This cymbal is no longer on show.' | t }}</p>
                <button type="button" class="text-button" (click)="lists.remove('cart', entry.id)">
                  {{ 'Remove' | t }}
                </button>
              </li>
            }
          }
        </ul>
        <section class="summary panel" [attr.aria-label]="'Summary' | t">
          <p>{{ countOf(buyable().length) }}</p>
          @if (total(); as sum) {
            <p class="total">
              <span>{{ 'Total' | t }}</span>
              <strong>{{ sum }}</strong>
            </p>
          }
          @if (unpriced()) {
            <p class="muted small">
              {{ 'Some cymbals have no price yet. Ask us and we will tell you.' | t }}
            </p>
          }
          <button
            type="button"
            class="button primary"
            [disabled]="!buyable().length"
            (click)="checkout.set(true)"
          >
            {{ 'Proceed to checkout' | t }}
          </button>
          @if (checkout()) {
            <p class="notice" role="status">
              {{ 'Paying online is coming soon. Your cart stays saved until then.' | t }}
            </p>
          }
        </section>
      </div>
    }
  `,
  styleUrl: './shop-list-items.scss',
  styles: `
    .cart {
      display: grid;
      gap: 1.25rem;
      align-items: start;
    }
    @media (min-width: 56rem) {
      .cart {
        grid-template-columns: 1fr 20rem;
      }
      .summary {
        position: sticky;
        top: 1rem;
      }
    }
    .summary {
      display: grid;
      gap: 0.75rem;

      p {
        margin: 0;
      }
    }
    .total {
      display: flex;
      justify-content: space-between;
      align-items: baseline;
      font-size: 1.15rem;
    }
  `,
})
export class CartPage {
  protected readonly lists = inject(ShopLists);
  private readonly currency = inject(ShopCurrency);

  protected readonly reason = REASONS.cart;
  protected readonly describeError = describeError;
  protected readonly nameOf = nameOf;
  protected readonly captionOf = captionOf;
  protected readonly priceOf = priceOf;
  protected readonly pictureOf = pictureOf;
  protected readonly countOf = countOf;
  /** Whether the person has tapped the checkout, which only says that it is coming. */
  protected readonly checkout = signal(false);

  protected readonly exhibits = httpResource<Exhibit[]>(() =>
    this.lists.signedIn() ? '/api/showroom/cymbals' : undefined,
  );

  /** Newest first, as they were put in. */
  protected readonly entries = computed(() => {
    const shown = new Map(
      (this.exhibits.hasValue() ? this.exhibits.value() : []).map((each) => [each.id, each]),
    );
    const code = this.currency.code();
    return this.lists.cart().map((id) => {
      const exhibit = shown.get(id);
      return { id, exhibit: exhibit ? pricedIn(exhibit, code) : null };
    });
  });

  protected readonly buyable = computed(() =>
    this.entries()
      .map((each) => each.exhibit)
      .filter((one): one is Exhibit => one?.availability === 'AVAILABLE_FOR_PURCHASE'),
  );

  protected readonly unpriced = computed(() => this.buyable().some((one) => !one.price));

  /**
   * Only added up within one currency. Where a price had to be converted, the sum is only
   * approximate, as each price is.
   */
  protected readonly total = computed(() => {
    const priced = this.buyable().filter((one) => one.price);
    if (!priced.length) {
      return null;
    }
    const currencies = new Set(priced.map((one) => one.price!.currency));
    if (currencies.size > 1) {
      return null;
    }
    const amount = priced.reduce((sum, one) => sum + one.price!.amount, 0);
    const currency = priced[0].price!.currency;
    const converted = priced.some((one) => one.price!.set);
    return converted
      ? `≈ ${formatMoney({ amount: Math.round(amount), currency }, true)}`
      : formatMoney({ amount, currency });
  });

  constructor() {
    void this.lists.load();
  }
}
