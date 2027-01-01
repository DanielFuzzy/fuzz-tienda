import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { AuthService } from '../../core/auth/auth.service';
import { Questions } from '../../shared/questions';
import { TranslatePipe, t } from '../../shared/i18n/i18n';
import { ClientOffer, OFFER_STATES, OffersApi } from '../offers/offers.api';
import { OFFER_REASON, dayOf, moneyOf, statusOf } from './offer-form';

/**
 * The prices that a person proposed, with what the shop answered. They answer a price of the
 * shop's own here, and take back what waits.
 */
@Component({
  selector: 'cv-my-offers-page',
  imports: [RouterLink, TranslatePipe],
  template: `
    <p>
      <a routerLink="/catalogo/platillos">← {{ 'Back to the collection' | t }}</a>
    </p>
    <div class="page-head">
      <div>
        <h1>{{ 'My offers' | t }}</h1>
        <p class="muted">{{ 'The prices you proposed for used cymbals.' | t }}</p>
      </div>
    </div>
    @if (error(); as message) {
      <p class="notice error" role="alert">{{ message }}</p>
    }
    @if (signedIn() === false) {
      <div class="empty notice">
        <p>{{ 'Sign in to see your offers.' | t }}</p>
        <a
          class="button primary"
          routerLink="/login"
          [queryParams]="{ returnTo: '/catalogo/ofertas', para: reason }"
          >{{ 'Sign in' | t }}</a
        >
      </div>
    } @else if (offers() === null) {
      <p class="muted" role="status">{{ 'Loading…' | t }}</p>
    } @else if (!offers()!.length) {
      <div class="empty notice">
        <p>{{ 'You have made no offers yet.' | t }}</p>
        <a class="button" routerLink="/catalogo/platillos">{{ 'Go to the collection' | t }}</a>
      </div>
    } @else {
      <ul class="offers">
        @for (offer of offers(); track offer.id) {
          <li>
            <div class="head">
              <a [routerLink]="['/catalogo', offer.cymbalId]">{{ offer.cymbalName }}</a>
              <span class="state" [class.open]="offer.state === 'COUNTERED'">{{
                states[offer.state]
              }}</span>
            </div>
            <p class="muted small">{{ summaryOf(offer) }}</p>
            <p>{{ statusOf(offer) }}</p>
            @if (offer.reply) {
              <blockquote>
                <span class="muted small">{{ 'Message from the shop' | t }}</span>
                {{ offer.reply }}
              </blockquote>
            }
            @if (offer.state === 'COUNTERED') {
              <div class="actions">
                <button
                  type="button"
                  class="button primary"
                  [disabled]="busy()"
                  (click)="act(offer, 'take')"
                >
                  {{ 'Accept {0}' | t: moneyOf(offer.counter, offer) }}
                </button>
                <button
                  type="button"
                  class="button"
                  [disabled]="busy()"
                  (click)="act(offer, 'refuse')"
                >
                  {{ 'Turn it down' | t }}
                </button>
              </div>
            } @else if (offer.state === 'PENDING') {
              <button
                type="button"
                class="text-button"
                [disabled]="busy()"
                (click)="act(offer, 'refuse')"
              >
                {{ 'Take the offer back' | t }}
              </button>
            } @else if (offer.state === 'ACCEPTED') {
              <p class="muted small">
                {{
                  'Put it in your cart: you pay the agreed price there. If paying online is not available, write to the shop.'
                    | t
                }}
              </p>
            }
          </li>
        }
      </ul>
    }
  `,
  styles: `
    .offers {
      display: grid;
      gap: 0.75rem;
      margin: 0;
      padding: 0;
      list-style: none;
    }
    li {
      padding: 0.9rem 1rem;
      border: 1px solid var(--line);
      border-radius: 12px;
      background: var(--surface);
      overflow-wrap: anywhere;
    }
    .head {
      display: flex;
      flex-wrap: wrap;
      justify-content: space-between;
      gap: 0.5rem;
      margin: 0 0 0.4rem;
    }
    .head a {
      color: inherit;
      font-weight: 650;
    }
    .state {
      font-size: 0.875rem;
      color: var(--ink-muted);
    }
    .state.open {
      color: var(--bronze);
      font-weight: 650;
    }
    p {
      margin: 0 0 0.5rem;
    }
    blockquote {
      display: grid;
      gap: 0.2rem;
      margin: 0 0 0.75rem;
      padding: 0.5rem 0.75rem;
      border-left: 3px solid var(--line);
    }
    .actions {
      display: flex;
      flex-wrap: wrap;
      gap: 0.5rem;
    }
    .small {
      font-size: 0.875rem;
    }
    .empty {
      display: grid;
      justify-items: start;
      gap: 0.75rem;
    }
  `,
})
export class MyOffersPage {
  private readonly api = inject(OffersApi);
  private readonly questions = inject(Questions);
  private readonly auth = inject(AuthService);

  protected readonly reason = OFFER_REASON;
  protected readonly states = OFFER_STATES;
  protected readonly statusOf = statusOf;
  protected readonly moneyOf = moneyOf;
  protected readonly signedIn = signal<boolean | null>(null);
  /** Newest first. Null while loading. */
  protected readonly offers = signal<ClientOffer[] | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  constructor() {
    void this.load();
  }

  protected summaryOf(offer: ClientOffer): string {
    return t(
      'You offered {0} on {1}. The shop asked {2}.',
      moneyOf(offer.amount, offer),
      dayOf(offer.createdAt),
      moneyOf(offer.asked, offer),
    );
  }

  /** Takes the shop's price, or says no: to it, or to the offer that waits. */
  protected async act(offer: ClientOffer, how: 'take' | 'refuse'): Promise<void> {
    if (!(await this.sure(offer, how))) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      const changed = await this.send(offer, how);
      const all = this.offers() ?? [];
      this.offers.set(all.map((each) => (each.id === changed.id ? changed : each)));
    } catch (error) {
      this.error.set(describeError(error));
      await this.load();
    } finally {
      this.busy.set(false);
    }
  }

  private sure(offer: ClientOffer, how: 'take' | 'refuse'): Promise<boolean> {
    const no = t('Not yet');
    if (how === 'take') {
      const price = moneyOf(offer.counter, offer);
      return this.questions.ask({
        title: t('Accept {0} for {1}?', price, offer.cymbalName),
        detail: t('You agree on this price with the shop. You pay later.'),
        yes: t('Accept {0}', price),
        no,
      });
    }
    const waits = offer.state === 'PENDING';
    return this.questions.ask({
      title: waits
        ? t('Take back your offer for {0}?', offer.cymbalName)
        : t('Turn down the price for {0}?', offer.cymbalName),
      detail: t('This can’t be undone.'),
      yes: waits ? t('Take the offer back') : t('Turn it down'),
      no,
      danger: true,
    });
  }

  private send(offer: ClientOffer, how: 'take' | 'refuse'): Promise<ClientOffer> {
    return how === 'take' ? this.api.takeCounter(offer.id) : this.api.withdraw(offer.id);
  }

  private async load(): Promise<void> {
    const session = await this.auth.current().catch(() => null);
    if (!session?.authenticated) {
      this.signedIn.set(false);
      return;
    }
    this.signedIn.set(true);
    try {
      this.offers.set(await this.api.mine());
    } catch (error) {
      this.error.set(describeError(error));
      this.offers.set([]);
    }
  }
}
