import { httpResource } from '@angular/common/http';
import { Component, computed, effect, inject, input, linkedSignal, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { TranslatePipe } from '../../shared/i18n/i18n';
import { formatMoney } from '../../shared/money';
import { CONFIDENCES, PricingApi, REASONS, WaitingPrice } from './pricing.api';

const LOOK_AGAIN_MILLISECONDS = 1500;
const MOST_LOOKS = 6;

/** Prices suggested without being asked. Nothing is asked for a cymbal until the owner says so. */
@Component({
  selector: 'cv-waiting-prices',
  imports: [RouterLink, TranslatePipe],
  template: `
    @if (priced().length || unpriced().length || error()) {
      <section class="panel" aria-labelledby="waiting-heading">
        <h2 id="waiting-heading">{{ 'Prices to approve' | t }}</h2>
        @if (error(); as message) {
          <p class="notice error" role="alert">{{ message }}</p>
        }
        <ul>
          @for (each of priced(); track each.suggestion.id) {
            <li>
              <div>
                <a [routerLink]="['/cymbals', each.cymbalId]" fragment="price">{{
                  each.cymbalName
                }}</a>
                <p>
                  <strong>{{ money(each.suggestion.price!, each.currency) }}</strong>
                  · {{ confidences[each.suggestion.confidence!] }}
                </p>
                <p class="muted">
                  {{
                    'Between {0} and {1}.'
                      | t
                        : money(each.suggestion.lowest!, each.currency)
                        : money(each.suggestion.highest!, each.currency)
                  }}
                  {{ reasons[each.suggestion.reasons[0]] }}
                </p>
              </div>
              <div class="actions">
                <button
                  type="button"
                  class="button primary"
                  [disabled]="busy()"
                  [attr.aria-label]="'Accept price: {0}' | t: each.cymbalName"
                  (click)="accept(each)"
                >
                  {{ 'Accept price' | t }}
                </button>
                <a class="button" [routerLink]="['/cymbals', each.cymbalId]" fragment="price">{{
                  'Change it, or see why' | t
                }}</a>
              </div>
            </li>
          }
          @for (each of unpriced(); track each.cymbalId) {
            <li>
              <div>
                <a [routerLink]="['/cymbals', each.cymbalId]" fragment="price">{{
                  each.cymbalName
                }}</a>
                <p class="muted">
                  {{
                    each.searching
                      ? ('Searching the web for used prices in Mexico. This can take some minutes.'
                        | t)
                      : reasons.TOO_LITTLE_EVIDENCE
                  }}
                </p>
              </div>
            </li>
          }
        </ul>
      </section>
    }
  `,
  styles: `
    ul {
      margin: 0;
      padding: 0;
      list-style: none;
    }
    li {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: 0.75rem;
      padding: 0.75rem 0;
      overflow-wrap: anywhere;
    }
    li + li {
      border-top: 1px solid var(--line);
    }
    p {
      margin: 0.2rem 0 0;
    }
  `,
})
export class WaitingPrices {
  private readonly api = inject(PricingApi);

  /** Only these, which were just registered. Without it, all that have a price. */
  readonly cymbals = input<readonly string[]>();

  protected readonly confidences = CONFIDENCES;
  protected readonly reasons = REASONS;
  private readonly found = httpResource<WaitingPrice[]>(() => '/api/price-suggestions/waiting');
  /** Kept while a fresh answer is on its way. */
  private readonly all = linkedSignal<WaitingPrice[] | undefined, WaitingPrice[]>({
    source: () => (this.found.hasValue() ? this.found.value() : undefined),
    computation: (now, before) => now ?? before?.value ?? [],
  });
  private readonly shown = computed(() => {
    const only = this.cymbals();
    return only ? this.all().filter((each) => only.includes(each.cymbalId)) : this.all();
  });
  protected readonly priced = computed(() =>
    this.shown().filter((each) => each.suggestion.price !== null),
  );
  /** New ones without a price in any market. Later they would only be noise. */
  protected readonly unpriced = computed(() => {
    if (!this.cymbals()) {
      return [];
    }
    const priced = new Set(this.priced().map((each) => each.cymbalId));
    // The market that is being searched says more than the other one.
    const inOrder = [...this.shown()].sort((a, b) => Number(b.searching) - Number(a.searching));
    const rest = inOrder.filter(
      (each) => !priced.has(each.cymbalId) && !this.decided().has(each.cymbalId),
    );
    return rest.filter(
      (each, at) => rest.findIndex((other) => other.cymbalId === each.cymbalId) === at,
    );
  });
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  private readonly decided = signal<ReadonlySet<string>>(new Set());
  private looks = 0;
  private waits = 0;

  constructor() {
    // Without a price, the market is searched, which takes up to some minutes.
    effect((onCleanup) => {
      const searching = this.shown().some((each) => each.searching);
      if (this.cymbals() && searching && !this.found.isLoading() && this.waits < 100) {
        const timer = setTimeout(() => {
          this.waits++;
          this.found.reload();
        }, 4000);
        onCleanup(() => clearTimeout(timer));
      }
    });
    // The price of a new cymbal is worked out a moment after it was registered.
    effect((onCleanup) => {
      const known = new Set([...this.decided(), ...this.shown().map((each) => each.cymbalId)]);
      const missing = (this.cymbals() ?? []).some((each) => !known.has(each));
      if (missing && !this.found.isLoading() && this.looks < MOST_LOOKS) {
        const timer = setTimeout(() => {
          this.looks++;
          this.found.reload();
        }, LOOK_AGAIN_MILLISECONDS);
        onCleanup(() => clearTimeout(timer));
      }
    });
  }

  protected money(amount: number, currency: string): string {
    return formatMoney({ amount, currency });
  }

  protected async accept({ cymbalId, suggestion }: WaitingPrice): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await this.api.decide(suggestion.id, 'ACCEPTED');
      this.decided.update((all) => new Set(all).add(cymbalId));
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
      this.found.reload();
    }
  }
}
