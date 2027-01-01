import { httpResource } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { TranslatePipe } from '../../shared/i18n/i18n';
import { formatMoney } from '../../shared/money';
import { leaveTo } from '../../shared/leave';
import { CheckoutState, OrdersApi } from '../orders/orders.api';
import { Disc } from '../../shared/disc';
import { AvailabilityBadge } from './availability-badge';
import { ContactButtons } from './contact-buttons';
import { Exhibit, captionOf, countOf, nameOf, pictureOf, priceOf } from './showroom.api';
import { ShopCurrency, pricedIn } from './shop-currency';
import { REASONS, ShopLists } from './shop-lists';

/**
 * What a person means to buy. They pay on Stripe's own page, exactly the amount and currency that
 * the owner has set. The server decides again what can be bought and for how much.
 */
@Component({
  selector: 'cv-cart-page',
  imports: [AvailabilityBadge, ContactButtons, Disc, RouterLink, TranslatePipe],
  host: { '(window:pageshow)': 'cameBack($event)' },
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
      <p class="notice error" role="alert">
        {{ describeError(problem) }}
        <button type="button" class="text-button" (click)="exhibits.reload()">
          {{ 'Try again' | t }}
        </button>
      </p>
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
                <a
                  class="picture"
                  [routerLink]="['/catalogo', one.id]"
                  tabindex="-1"
                  aria-hidden="true"
                >
                  @if (pictureOf(one); as picture) {
                    <img [class.photo]="!one.cutOut" [src]="picture" alt="" loading="lazy" />
                  } @else {
                    <cv-disc [inches]="one.diameterInches" />
                  }
                </a>
                <div class="about">
                  <a [routerLink]="['/catalogo', one.id]">{{ nameOf(one) }}</a>
                  <p class="muted">{{ captionOf(one) }}</p>
                  @if (!canBeBought(one)) {
                    <cv-availability-badge [availability]="one.availability" />
                    <p class="muted small">{{ 'It can no longer be bought.' | t }}</p>
                  }
                </div>
                <div class="side">
                  @if (canBeBought(one) && priceOf(one); as price) {
                    <strong>{{ price }}</strong>
                    @if (entry.agreed) {
                      <span class="muted small">{{ 'Your agreed price' | t }}</span>
                    }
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
          @if (total() !== charge() && total(); as sum) {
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
          @if (checkout.hasValue() && checkout.value().available) {
            @let state = checkout.value();
            @if (charge(); as exact) {
              <p class="charge">
                <span>{{ 'You pay now' | t }}</span>
                <strong>{{ exact }}</strong>
              </p>
              <p class="muted small">
                {{
                  (state.taxIncluded
                    ? 'Only the cymbals, with IVA included. Shipping is not included: we will agree on it with you after the payment.'
                    : 'Only the cymbals. Shipping is not included: we will agree on it with you after the payment. No taxes are added.'
                  ) | t
                }}
              </p>
            }
            @if (state.test) {
              <p class="notice small">
                {{
                  'Stripe is in test mode. No money moves, but the cymbals are really marked as sold.'
                    | t
                }}
              </p>
            }
            @if (blocked()) {
              <p class="notice small">
                {{ 'Remove what can’t be bought online to go on.' | t }}
              </p>
            } @else if (mixed()) {
              <p class="notice small">
                {{ 'These cymbals have prices in different currencies. Buy them separately.' | t }}
              </p>
            }
            @if (paying()) {
              <p class="notice small" role="status">
                {{ 'These cymbals are reserved for you while you pay.' | t }}
              </p>
            }
            @if (problem(); as message) {
              <p class="notice error" role="alert">{{ message }}</p>
            }
            <button
              type="button"
              class="button primary"
              [disabled]="busy() || blocked() || mixed()"
              (click)="pay()"
            >
              {{ (busy() ? 'One moment…' : 'Proceed to checkout') | t }}
            </button>
            @if (paying()) {
              <button type="button" class="text-button" [disabled]="busy()" (click)="cancel()">
                {{ 'Don’t buy them for now' | t }}
              </button>
            }
          } @else if (checkout.hasValue()) {
            <p class="notice" role="status">
              {{ 'Paying online is not available yet. Your cart stays saved.' | t }}
            </p>
          } @else if (checkout.error(); as failed) {
            <p class="notice error" role="alert">{{ describeError(failed) }}</p>
          }
          @if (askInstead()) {
            <cv-contact-buttons [exhibits]="buyable()" [heading]="'Write to us to buy' | t" />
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
    .total,
    .charge {
      display: flex;
      justify-content: space-between;
      align-items: baseline;
      gap: 1rem;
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
  private readonly orders = inject(OrdersApi);
  protected readonly checkout = httpResource<CheckoutState>(() =>
    this.lists.signedIn() ? '/api/me/checkout' : undefined,
  );
  /** A tap on the button is on its way, so that a second one does nothing. */
  protected readonly busy = signal(false);
  protected readonly problem = signal<string | null>(null);

  protected readonly exhibits = httpResource<Exhibit[]>(() =>
    this.lists.signedIn() ? '/api/showroom/cymbals' : undefined,
  );

  /** After an offer, or while a payment is open, when the shop shows others no price at all. */
  private readonly ownPrices = computed(
    () =>
      new Map(
        (this.checkout.hasValue() ? this.checkout.value().ownPrices : []).map((each) => [
          each.cymbalId,
          each,
        ]),
      ),
  );

  /** Newest first, as they were put in. */
  protected readonly entries = computed(() => {
    const shown = new Map(
      (this.exhibits.hasValue() ? this.exhibits.value() : []).map((each) => [each.id, each]),
    );
    const code = this.currency.code();
    return this.lists.cart().map((id) => {
      const exhibit = shown.get(id);
      const own = this.ownPrices().get(id);
      const shownPrice = own
        ? { ...exhibit, price: { ...own.price, converted: [] } }
        : exhibit && pricedIn(exhibit, code);
      return {
        id,
        exhibit: exhibit && shownPrice ? (shownPrice as Exhibit) : null,
        agreed: !!own?.agreed,
      };
    });
  });

  protected readonly buyable = computed(() =>
    this.entries()
      .map((each) => each.exhibit)
      .filter((one): one is Exhibit => !!one && this.canBeBought(one)),
  );

  /** Whatever a payment page is already open for looks reserved to everybody else. */
  private readonly own = computed(
    () => new Set(this.checkout.hasValue() ? this.checkout.value().openCymbals : []),
  );
  protected readonly paying = computed(() => this.own().size > 0);

  /** Nothing is left out of a purchase silently, so they have to go first. */
  protected readonly blocked = computed(
    () => this.buyable().length < this.entries().length || this.unpriced(),
  );

  /** As the owner has set them, never converted. */
  private readonly prices = computed(() =>
    this.buyable().flatMap((one) => (one.price ? [one.price.set ?? one.price] : [])),
  );
  protected readonly mixed = computed(
    () => new Set(this.prices().map((price) => price.currency)).size > 1,
  );
  /** Exactly what Stripe will collect. */
  protected readonly charge = computed(() => {
    const prices = this.prices();
    if (!prices.length || this.blocked() || this.mixed()) {
      return null;
    }
    // In cents, because sums of fractions are not exact.
    const cents = prices.reduce((sum, price) => sum + Math.round(price.amount * 100), 0);
    return formatMoney({ amount: cents / 100, currency: prices[0].currency });
  });

  protected readonly unpriced = computed(() => this.buyable().some((one) => !one.price));

  /** Whatever can't be paid here can still be bought by writing to the shop. */
  protected readonly askInstead = computed(
    () =>
      this.buyable().length > 0 &&
      (this.unpriced() ||
        !!this.checkout.error() ||
        (this.checkout.hasValue() && !this.checkout.value().available)),
  );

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

  protected canBeBought(one: Exhibit): boolean {
    return one.availability === 'AVAILABLE_FOR_PURCHASE' || this.own().has(one.id);
  }

  protected async pay(): Promise<void> {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    this.problem.set(null);
    try {
      // It stays busy until the browser has left.
      leaveTo(await this.orders.startCheckout());
    } catch (problem) {
      this.problem.set(describeError(problem));
      this.busy.set(false);
      this.look();
    }
  }

  protected async cancel(): Promise<void> {
    this.busy.set(true);
    this.problem.set(null);
    try {
      await this.orders.cancelCheckout();
    } catch (problem) {
      this.problem.set(describeError(problem));
    } finally {
      this.busy.set(false);
      this.look();
    }
  }

  /** The browser's back button shows the page as it was left, with the button still busy. */
  protected cameBack(event: PageTransitionEvent): void {
    if (event.persisted) {
      this.busy.set(false);
      this.look();
    }
  }

  private look(): void {
    this.checkout.reload();
    this.exhibits.reload();
    void this.lists.refresh();
  }
}
