import { formatDate } from '@angular/common';
import { httpResource } from '@angular/common/http';
import { Component, computed, inject, input, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { AuthService } from '../../core/auth/auth.service';
import { TranslatePipe, locale, t } from '../../shared/i18n/i18n';
import { Money, formatMoney } from '../../shared/money';
import { ClientOffer, OFFER_STATES, Openness, OffersApi, isOpen } from '../offers/offers.api';

/** Why a visitor is sent to sign in from here. It is shown there, in the address. */
export const OFFER_REASON = 'oferta';

/**
 * Lets a client propose their own price for a used cymbal, where the shop takes offers. Visitors
 * see the button too, and sign in once they tap it. While an offer waits, it says where it stands.
 */
@Component({
  selector: 'cv-offer-form',
  imports: [ReactiveFormsModule, RouterLink, TranslatePipe],
  template: `
    @if (openness.value()?.open || current()) {
      <section class="offer" aria-labelledby="offer-title">
        <h2 id="offer-title">{{ 'Make an offer' | t }}</h2>
        @if (current(); as offer) {
          <p role="status">{{ status() }}</p>
          <a class="button" routerLink="/catalogo/ofertas">{{ 'See my offers' | t }}</a>
        } @else if (writing()) {
          <form [formGroup]="form" (ngSubmit)="send()">
            <p class="muted">
              {{ 'The shop asks {0}. What would you pay for this used cymbal?' | t: asked() }}
            </p>
            <div class="field">
              <label for="offer-amount">{{ 'Your offer in {0}' | t: price().currency }}</label>
              <input
                id="offer-amount"
                type="number"
                inputmode="numeric"
                min="1"
                step="1"
                formControlName="amount"
              />
            </div>
            <div class="field">
              <label for="offer-message">{{ 'A message for the shop, if you like' | t }}</label>
              <textarea id="offer-message" formControlName="message" maxlength="500"></textarea>
            </div>
            @if (error(); as message) {
              <p class="notice error" role="alert">{{ message }}</p>
            }
            <div class="actions">
              <button type="submit" class="button primary" [disabled]="busy()">
                {{ 'Send the offer' | t }}
              </button>
              <button type="button" class="button" (click)="writing.set(false)">
                {{ 'Cancel' | t }}
              </button>
            </div>
            <p class="muted small">{{ answerNote() }}</p>
          </form>
        } @else {
          <p class="muted small">
            {{ 'It is a used cymbal, so you can propose your own price.' | t }}
          </p>
          <button type="button" class="button primary" (click)="start()">
            {{ 'Make an offer' | t }}
          </button>
        }
      </section>
    }
  `,
  styles: `
    .offer {
      margin: 1rem 0 0;
      padding: 1rem 1.25rem;
      border: 1px solid var(--line);
      border-radius: 12px;
      background: var(--raised);
    }
    h2 {
      margin: 0 0 0.5rem;
      font-size: 1.05rem;
    }
    p {
      margin: 0 0 0.75rem;
    }
    form {
      display: grid;
      gap: 0.75rem;
    }
    .actions {
      display: flex;
      flex-wrap: wrap;
      gap: 0.5rem;
    }
    .small {
      font-size: 0.875rem;
    }
  `,
})
export class OfferForm {
  readonly cymbalId = input.required<string>();
  /** What the shop asks, in its own currency. Offers are made in it. */
  readonly price = input.required<Money>();

  private readonly api = inject(OffersApi);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  protected readonly openness = httpResource<Openness>(
    () => `/api/showroom/cymbals/${this.cymbalId()}/offers`,
  );
  protected readonly mine = signal<readonly ClientOffer[]>([]);
  protected readonly writing = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly form = new FormGroup({
    amount: new FormControl<number | null>(null),
    message: new FormControl('', { nonNullable: true }),
  });

  /** This person's offer on this cymbal that waits, or whose agreed price still holds. */
  protected readonly current = computed(() => {
    const id = this.cymbalId();
    const live = (offer: ClientOffer) => isOpen(offer.state) || offer.state === 'ACCEPTED';
    return this.mine().find((offer) => offer.cymbalId === id && live(offer)) ?? null;
  });
  protected readonly status = computed(() => {
    const offer = this.current();
    return offer ? statusOf(offer) : '';
  });
  protected readonly answerNote = computed(() =>
    t(
      'The shop answers within {0} days: it accepts, declines or proposes another price. Nothing is charged.',
      this.openness.value()?.answerDays ?? 3,
    ),
  );
  protected readonly asked = computed(() => formatMoney(this.price(), true));

  private signedIn: boolean | null = null;

  constructor() {
    void this.load();
  }

  protected async start(): Promise<void> {
    if (this.signedIn === null) {
      await this.load();
    }
    if (!this.signedIn) {
      await this.router.navigate(['/login'], {
        queryParams: { returnTo: this.router.url, para: OFFER_REASON },
      });
      return;
    }
    this.error.set(null);
    this.writing.set(true);
  }

  protected async send(): Promise<void> {
    const { amount, message } = this.form.getRawValue();
    if (!amount || amount <= 0) {
      this.error.set(t('Enter the amount you offer.'));
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      const offer = await this.api.make(this.cymbalId(), amount, message);
      this.mine.update((now) => [offer, ...now]);
      this.writing.set(false);
      this.form.reset();
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
    }
  }

  private async load(): Promise<void> {
    const session = await this.auth.current().catch(() => null);
    this.signedIn = session?.authenticated ?? false;
    if (this.signedIn) {
      this.mine.set(await this.api.mine().catch(() => []));
    }
  }
}

/** An amount of the offer, in its own currency. */
export function moneyOf(amount: number | null, offer: ClientOffer): string {
  return amount === null ? '' : formatMoney({ amount, currency: offer.currency }, true);
}

export function dayOf(moment: string): string {
  return formatDate(moment, 'mediumDate', locale());
}

/** Where an offer stands, in a sentence for the client. */
export function statusOf(offer: ClientOffer): string {
  const until = dayOf(offer.expiresAt);
  switch (offer.state) {
    case 'PENDING':
      return t('You offered {0}. The shop answers by {1}.', moneyOf(offer.amount, offer), until);
    case 'COUNTERED':
      return t(
        'The shop proposes {0} instead of your {1}. You can answer until {2}.',
        moneyOf(offer.counter, offer),
        moneyOf(offer.amount, offer),
        until,
      );
    case 'ACCEPTED':
      return t(
        'The shop accepted {0}. The price holds for you until {1}.',
        moneyOf(offer.agreed, offer),
        until,
      );
    default:
      return OFFER_STATES[offer.state];
  }
}
