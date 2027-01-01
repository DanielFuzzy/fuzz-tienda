import { httpResource } from '@angular/common/http';
import { Component, computed, inject, linkedSignal, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { TranslatePipe } from '../../shared/i18n/i18n';
import { formatMoney } from '../../shared/money';
import { Todo } from '../todo/todo';
import { CONFIDENCES, PricingApi, REASONS, WaitingPrice } from './pricing.api';

/** Prices suggested without being asked. Nothing is asked for a cymbal until the owner says so. */
@Component({
  selector: 'cv-waiting-prices',
  imports: [RouterLink, TranslatePipe],
  template: `
    @if (priced().length || error()) {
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
  private readonly todo = inject(Todo);

  protected readonly confidences = CONFIDENCES;
  protected readonly reasons = REASONS;
  private readonly found = httpResource<WaitingPrice[]>(() => '/api/price-suggestions/waiting');
  /** Kept while a fresh answer is on its way. */
  private readonly all = linkedSignal<WaitingPrice[] | undefined, WaitingPrice[]>({
    source: () => (this.found.hasValue() ? this.found.value() : undefined),
    computation: (now, before) => now ?? before?.value ?? [],
  });
  /** One without enough evidence has nothing to approve. */
  protected readonly priced = computed(() =>
    this.all().filter((each) => each.suggestion.price !== null),
  );
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected money(amount: number, currency: string): string {
    return formatMoney({ amount, currency });
  }

  protected async accept({ suggestion }: WaitingPrice): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await this.api.decide(suggestion.id, 'ACCEPTED');
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
      this.found.reload();
      this.todo.reload();
    }
  }
}
