import { httpResource } from '@angular/common/http';
import { Typed } from '../../shared/unsaved';
import { Component, effect, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { Questions } from '../../shared/questions';
import { TranslatePipe, t } from '../../shared/i18n/i18n';
import { dayOf, moneyOf } from '../showroom/offer-form';
import { Todo } from '../todo/todo';
import { Answer, OFFER_STATES, OfferRules, OffersApi, ShopOffer } from './offers.api';

/**
 * For admins: whether clients may propose prices, how low they may go, and every offer with its
 * answer. Each answer goes to the client by email, once emails go out.
 */
@Component({
  selector: 'cv-offers-page',
  imports: [Typed, ReactiveFormsModule, RouterLink, TranslatePipe],
  template: `
    <div class="page-head">
      <div>
        <h1>{{ 'Offers' | t }}</h1>
        <p class="muted">{{ 'Prices that clients propose for used cymbals.' | t }}</p>
      </div>
    </div>

    @if (error(); as message) {
      <p class="notice error" role="alert">{{ message }}</p>
    }
    @if (notice(); as message) {
      <p class="notice" role="status">{{ message }}</p>
    }

    @if (rules.value(); as rules) {
      <form class="panel rules" [formGroup]="form" (ngSubmit)="saveRules()">
        <label class="switch">
          <input type="checkbox" formControlName="enabled" />
          {{ 'Clients can make offers' | t }}
        </label>
        <div class="field">
          <label for="minimum">{{ 'Lowest offer, in percent of the price' | t }}</label>
          <input id="minimum" type="number" min="1" max="99" formControlName="minimum" />
        </div>
        <button class="button primary" [disabled]="busy()">{{ 'Save' | t }}</button>
        <p class="muted hint">{{ rulesNote(rules) }}</p>
      </form>
    }

    <div class="filter" role="group" [attr.aria-label]="'Show' | t">
      <button
        type="button"
        class="button"
        [attr.aria-pressed]="openOnly()"
        (click)="openOnly.set(true)"
      >
        {{ 'Waiting and agreed' | t }}
      </button>
      <button
        type="button"
        class="button"
        [attr.aria-pressed]="!openOnly()"
        (click)="openOnly.set(false)"
      >
        {{ 'All offers' | t }}
      </button>
    </div>

    @if (offers.error(); as problem) {
      <p class="notice error" role="alert">{{ describeError(problem) }}</p>
    } @else if (offers.value(); as offers) {
      @if (!offers.length) {
        <p class="muted">{{ 'No offers here.' | t }}</p>
      }
      <ul class="offers">
        @for (offer of offers; track offer.id) {
          <li>
            <div class="head">
              <a [routerLink]="['/cymbals', offer.cymbalId]">{{ offer.cymbalName }}</a>
              <span class="state">{{ states[offer.state] }}</span>
            </div>
            <p>{{ offerLine(offer) }}</p>
            <p class="muted small">{{ clientLine(offer) }}</p>
            @if (offer.message) {
              <blockquote>{{ offer.message }}</blockquote>
            }
            @if (answerLine(offer); as line) {
              <p>{{ line }}</p>
            }
            @if (offer.reply) {
              <p class="muted small">{{ 'Your message: {0}' | t: offer.reply }}</p>
            }
            @if (offer.state === 'PENDING') {
              <div cvTyped class="answer">
                <div class="field">
                  <label [for]="'note-' + offer.id">{{ 'Your message' | t }}</label>
                  <textarea #note [id]="'note-' + offer.id" maxlength="500"></textarea>
                </div>
                <div class="field">
                  <label [for]="'price-' + offer.id">{{ 'Your price' | t }}</label>
                  <input #price [id]="'price-' + offer.id" type="number" min="1" step="1" />
                </div>
                <div class="actions">
                  <button
                    type="button"
                    class="button primary"
                    [disabled]="busy()"
                    (click)="answer(offer, 'accept', note.value, null)"
                  >
                    {{ 'Accept {0}' | t: moneyOf(offer.amount, offer) }}
                  </button>
                  <button
                    type="button"
                    class="button"
                    [disabled]="busy()"
                    (click)="answer(offer, 'counter', note.value, price.value)"
                  >
                    {{ 'Propose your price' | t }}
                  </button>
                  <button
                    type="button"
                    class="button"
                    [disabled]="busy()"
                    (click)="answer(offer, 'decline', note.value, null)"
                  >
                    {{ 'Decline' | t }}
                  </button>
                </div>
              </div>
            }
            <button
              type="button"
              class="text-button"
              [disabled]="busy()"
              (click)="fixPrice(offer, !offer.fixedPrice)"
            >
              {{ fixLabel(offer) }}
            </button>
          </li>
        }
      </ul>
    } @else {
      <p class="muted" role="status">{{ 'Loading…' | t }}</p>
    }
  `,
  styles: `
    .rules {
      display: flex;
      flex-wrap: wrap;
      align-items: end;
      gap: 1rem;
      margin-bottom: 1.5rem;
    }
    .rules .field {
      flex: 0 1 16rem;
    }
    .switch {
      display: flex;
      align-items: center;
      gap: 0.5rem;
      min-height: 2.75rem;
      font-weight: 600;
    }
    .hint {
      flex-basis: 100%;
      margin: 0;
      font-size: 0.875rem;
    }
    .filter {
      display: flex;
      flex-wrap: wrap;
      gap: 0.5rem;
      margin-bottom: 1rem;
    }
    .filter [aria-pressed='true'] {
      border-color: var(--bronze);
      font-weight: 650;
    }
    .offers {
      display: grid;
      gap: 0.75rem;
      margin: 0;
      padding: 0;
      list-style: none;
    }
    .offers li {
      padding: 1rem;
      border-radius: var(--radius);
      background: var(--surface);
      overflow-wrap: anywhere;
    }
    .head {
      display: flex;
      flex-wrap: wrap;
      justify-content: space-between;
      gap: 0.5rem;
      margin-bottom: 0.4rem;
    }
    .head a {
      font-weight: 650;
    }
    .state {
      font-size: 0.875rem;
      color: var(--ink-muted);
    }
    p {
      margin: 0 0 0.5rem;
    }
    .small {
      font-size: 0.875rem;
    }
    blockquote {
      margin: 0 0 0.75rem;
      padding: 0.5rem 0.75rem;
      border-left: 3px solid var(--line);
    }
    .answer {
      display: grid;
      gap: 0.75rem;
      margin: 0.75rem 0;
    }
  `,
})
export class OffersPage {
  private readonly api = inject(OffersApi);
  private readonly todo = inject(Todo);
  private readonly questions = inject(Questions);

  protected readonly describeError = describeError;
  protected readonly states = OFFER_STATES;
  protected readonly moneyOf = moneyOf;
  protected readonly openOnly = signal(true);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly notice = signal<string | null>(null);

  protected readonly rules = httpResource<OfferRules>(() => '/api/offers/rules');
  protected readonly offers = httpResource<ShopOffer[]>(
    () => `/api/offers?open=${this.openOnly()}`,
  );
  protected readonly form = new FormGroup({
    enabled: new FormControl(false, { nonNullable: true }),
    minimum: new FormControl(70, { nonNullable: true }),
  });

  constructor() {
    effect(() => {
      if (this.rules.hasValue()) {
        const { enabled, minimumPercent } = this.rules.value();
        this.form.setValue({ enabled, minimum: minimumPercent });
      }
    });
  }

  protected rulesNote(rules: OfferRules): string {
    return t(
      'An offer waits {0} days for your answer, and your price {1} days for the client. An agreed price holds {2} days. A client makes at most {3} offers on one cymbal.',
      rules.answerDays,
      rules.counterDays,
      rules.agreedDays,
      rules.triesPerCymbal,
    );
  }

  protected offerLine(offer: ShopOffer): string {
    const share = Math.round((offer.amount / offer.asked) * 100);
    return t(
      'Offers {0} for {1}, which is {2}% of it, on {3}.',
      moneyOf(offer.amount, offer),
      moneyOf(offer.asked, offer),
      share,
      dayOf(offer.createdAt),
    );
  }

  protected clientLine(offer: ShopOffer): string {
    if (!offer.clientEmail) {
      return t('The account of this client is gone');
    }
    return `${offer.clientName} · ${offer.clientEmail}`;
  }

  protected fixLabel(offer: ShopOffer): string {
    return offer.fixedPrice
      ? t('Take offers on this cymbal again')
      : t('Fix the price: no more offers on this cymbal');
  }

  /** What was decided, and until when it holds or waits. */
  protected answerLine(offer: ShopOffer): string | null {
    const until = dayOf(offer.expiresAt);
    switch (offer.state) {
      case 'PENDING':
        return t('Answer by {0}, or it expires.', until);
      case 'COUNTERED':
        return t(
          'You proposed {0}. The client can answer until {1}.',
          moneyOf(offer.counter, offer),
          until,
        );
      case 'ACCEPTED':
        return t(
          'Agreed at {0} until {1}. Get in touch with the client for the payment and the delivery.',
          moneyOf(offer.agreed, offer),
          until,
        );
      default:
        return null;
    }
  }

  protected async saveRules(): Promise<void> {
    const { enabled, minimum } = this.form.getRawValue();
    await this.act(async () => {
      this.rules.set(await this.api.changeRules(enabled, Math.round(Number(minimum))));
      this.notice.set(enabled ? t('Clients can make offers now.') : t('Offers are off.'));
    });
  }

  protected async answer(
    offer: ShopOffer,
    how: Answer,
    note: string,
    price: string | null,
  ): Promise<void> {
    if (how === 'counter' && !(Number(price) > 0)) {
      this.error.set(t('Enter your price first.'));
      return;
    }
    if (!(await this.sure(offer, how, price))) {
      return;
    }
    await this.act(async () => {
      await this.api.answer(offer, how, note, how === 'counter' ? Number(price) : null);
      this.notice.set(t('Sent. The client sees your answer on their offers.'));
    });
  }

  /** The client reads the answer at once, so it can't be taken back. */
  private sure(offer: ShopOffer, how: Answer, price: string | null): Promise<boolean> {
    const client = offer.clientName || t('The client');
    const asking = { yes: t('Send the answer'), no: t('Not yet') };
    switch (how) {
      case 'accept':
        return this.questions.ask({
          ...asking,
          title: t('Accept {0} for {1}?', moneyOf(offer.amount, offer), offer.cymbalName),
          detail: t(
            '{0} can buy it at this price for {1} days. This can’t be undone.',
            client,
            this.rules.value()?.agreedDays ?? 7,
          ),
          yes: t('Accept {0}', moneyOf(offer.amount, offer)),
        });
      case 'counter':
        return this.questions.ask({
          ...asking,
          title: t('Propose {0} for {1}?', moneyOf(Number(price), offer), offer.cymbalName),
          detail: t('{0} can accept it at once. This can’t be undone.', client),
        });
      default:
        return this.questions.ask({
          ...asking,
          title: t('Decline {0} for {1}?', moneyOf(offer.amount, offer), offer.cymbalName),
          detail: t('{0} is told at once. This can’t be undone.', client),
          danger: true,
        });
    }
  }

  protected async fixPrice(offer: ShopOffer, fixed: boolean): Promise<void> {
    await this.act(async () => {
      await this.api.fixPrice(offer.cymbalId, fixed);
      const name = offer.cymbalName;
      if (fixed) {
        this.notice.set(t('{0} takes no more offers.', name));
      } else {
        this.notice.set(t('{0} takes offers again.', name));
      }
    });
  }

  private async act(work: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    this.notice.set(null);
    try {
      await work();
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
      this.offers.reload();
      this.todo.reload();
    }
  }
}
