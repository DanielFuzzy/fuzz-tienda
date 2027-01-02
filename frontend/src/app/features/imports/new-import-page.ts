import { httpResource } from '@angular/common/http';
import { Component, computed, inject, input, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { TranslatePipe, t } from '../../shared/i18n/i18n';
import { Messages } from '../../shared/messages';
import { formatMoney } from '../../shared/money';
import { Typed, Unsaved } from '../../shared/unsaved';
import { today } from '../deliveries/deliveries.api';
import { OfferDetail, Quote } from '../scout/scout.api';
import {
  AMOUNT_NAMES,
  EBAY_AMOUNTS,
  ESTAFETA_QUESTION,
  ESTAFETA_QUESTIONS,
  ImportCosts,
  ImportView,
  ImportsApi,
  NO_COSTS,
  amount,
  expectedOf,
} from './imports.api';

/**
 * Begins to follow a purchase that the owner has just paid on eBay. The amounts come from the
 * quote, and the owner corrects them to what eBay really charged.
 */
@Component({
  selector: 'cv-new-import-page',
  imports: [RouterLink, TranslatePipe, Typed],
  template: `
    <p>
      <a routerLink="/deliveries">{{ '← On their way' | t }}</a>
    </p>
    <h1>{{ 'Follow a purchase' | t }}</h1>
    <p>
      {{
        'For a cymbal that you have paid on eBay and that goes to your Estafeta address in Laredo. The app only takes notes: it never buys, pays or writes to anybody.'
          | t
      }}
    </p>
    <details>
      <summary>{{ 'Before your first purchase: ask Estafeta once' | t }}</summary>
      <p>
        {{
          'Cymbals are not on Estafeta’s list of what can be imported, and its terms only allow purchases for personal use. This email asks about both. You send it yourself, in Spanish.'
            | t
        }}
      </p>
      <p class="letter" lang="es">{{ question.body }}</p>
      <div class="actions">
        <a class="button" [href]="mail">{{ 'Write the email' | t }}</a>
        <button type="button" class="button" (click)="copy()">{{ 'Copy the text' | t }}</button>
        <span>{{ address }}</span>
      </div>
    </details>
    @if (followed(); as one) {
      <p class="notice">
        {{ 'You are following this purchase already.' | t }}
        <a [routerLink]="['/imports', one.id]">{{ one.name }}</a>
      </p>
    } @else if (loading()) {
      <p class="muted" role="status">{{ 'Loading…' | t }}</p>
    } @else {
      @if (find.error(); as problem) {
        <p class="notice error" role="alert">{{ describeError(problem) }}</p>
      }
      <form #form cvTyped class="panel" (submit)="$event.preventDefault(); save(form)">
        <div class="fields">
          <div class="field wide">
            <label for="import-name">{{ 'What did you buy?' | t }}</label>
            <input
              id="import-name"
              name="name"
              required
              maxlength="200"
              placeholder="Zildjian Planet Z Crash Ride 18″"
              autocomplete="off"
            />
            @if (title(); as listing) {
              <small>{{ 'The listing says: {0}' | t: listing }}</small>
            }
          </div>
          <div class="field">
            <label for="import-day">{{ 'Bought on' | t }}</label>
            <input id="import-day" name="on" type="date" required [value]="day" [max]="day" />
          </div>
          <div class="field">
            <label for="import-order">{{ 'eBay order number (optional)' | t }}</label>
            <input id="import-order" name="order" maxlength="100" autocomplete="off" />
          </div>
          @for (part of parts; track part) {
            <div class="field">
              <label [for]="'import-' + part">{{ amountNames[part] }} (USD)</label>
              <input
                [id]="'import-' + part"
                [name]="part"
                type="number"
                min="0"
                step="0.01"
                inputmode="decimal"
                [required]="part === 'price'"
                [value]="expected()?.[part] ?? ''"
              />
              <small>
                {{
                  (part === 'price'
                    ? 'What eBay really charged.'
                    : '0 if there was none. Empty if you don’t know yet.'
                  ) | t
                }}
              </small>
            </div>
          }
          <div class="field wide">
            <label for="import-note">{{ 'Note (optional)' | t }}</label>
            <textarea id="import-note" name="note" maxlength="2000"></textarea>
          </div>
        </div>
        @if (total(); as sum) {
          <p>
            {{ 'The quote expects {0} in total, with Estafeta. It is kept to compare.' | t: sum }}
          </p>
        } @else {
          <p class="muted">
            {{ 'There is no quote for this purchase, so nothing to compare with later.' | t }}
          </p>
        }
        @if (error(); as problem) {
          <p class="notice error" role="alert">{{ problem }}</p>
        }
        <div class="actions">
          <button type="submit" class="button primary" [disabled]="busy()">
            {{ 'Start to follow it' | t }}
          </button>
        </div>
      </form>
    }
  `,
  styles: `
    details {
      margin-bottom: 1.25rem;
    }
    summary {
      padding: 0.6rem 0;
      font-weight: 600;
      cursor: pointer;
    }
    .letter {
      padding: 0.75rem 1rem;
      border-radius: var(--radius);
      background: var(--surface);
      white-space: pre-line;
    }
    form .fields {
      margin-bottom: 1rem;
    }
  `,
})
export class NewImportPage {
  private readonly api = inject(ImportsApi);
  private readonly router = inject(Router);
  private readonly unsaved = inject(Unsaved);
  private readonly messages = inject(Messages);

  /** The find that was bought, if there is one. */
  readonly offer = input<string>();

  protected readonly describeError = describeError;
  protected readonly amountNames = AMOUNT_NAMES;
  protected readonly parts = EBAY_AMOUNTS;
  protected readonly day = today();
  protected readonly question = ESTAFETA_QUESTION;
  protected readonly address = ESTAFETA_QUESTIONS;
  protected readonly mail =
    `mailto:${ESTAFETA_QUESTIONS}?subject=${encodeURIComponent(ESTAFETA_QUESTION.subject)}` +
    `&body=${encodeURIComponent(ESTAFETA_QUESTION.body)}`;
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  /** From the quote by hand, which is stored nowhere. */
  private readonly handed = (this.router.currentNavigation()?.extras.state?.['expected'] ??
    null) as ImportCosts | null;

  protected readonly find = httpResource<OfferDetail>(() =>
    this.offer() ? `/api/marketwatch/opportunities/${this.offer()}` : undefined,
  );
  private readonly imports = httpResource<ImportView[]>(() =>
    this.offer() ? '/api/imports' : undefined,
  );
  /** When the seller accepted an offer, what it costs at that price. */
  private readonly agreed = httpResource<Quote>(() => {
    const offer = this.found();
    const taken = offer?.proposal?.answer === 'ACCEPTED' ? offer.proposal.amount.amount : null;
    return offer?.quote && taken !== null
      ? { url: `/api/marketwatch/opportunities/${offer.id}/quote`, params: { price: taken } }
      : undefined;
  });
  protected readonly loading = computed(
    () => this.find.isLoading() || this.imports.isLoading() || this.agreed.isLoading(),
  );
  protected readonly followed = computed(() =>
    this.imports.hasValue()
      ? this.imports.value().find((each) => each.offerId === this.offer())
      : undefined,
  );
  private readonly found = computed(() => (this.find.hasValue() ? this.find.value().offer : null));
  protected readonly title = computed(() => this.found()?.title ?? null);
  protected readonly expected = computed(
    () =>
      expectedOf(this.agreed.hasValue() ? this.agreed.value() : this.found()?.quote) ?? this.handed,
  );
  protected readonly total = computed(() => {
    const costs = this.expected();
    return costs
      ? formatMoney({
          amount: Object.values(costs).reduce<number>((sum, each) => sum + (each ?? 0), 0),
          currency: 'USD',
        })
      : null;
  });

  protected async copy(): Promise<void> {
    try {
      await navigator.clipboard.writeText(this.question.body);
      this.messages.say(t('Copied'));
    } catch {
      this.messages.say(t('It can’t be copied here. Select the text and copy it.'));
    }
  }

  protected async save(form: HTMLFormElement): Promise<void> {
    const field = (name: string) => (form.elements.namedItem(name) as HTMLInputElement).value;
    this.busy.set(true);
    this.error.set(null);
    try {
      const { id } = await this.api.start({
        offerId: this.found() ? (this.offer() ?? null) : null,
        name: field('name'),
        orderNumber: field('order').trim() || null,
        note: field('note').trim() || null,
        boughtOn: field('on'),
        expected: this.expected(),
        paid: {
          ...NO_COSTS,
          price: amount(field('price')),
          shipping: amount(field('shipping')),
          salesTax: amount(field('salesTax')),
        },
      });
      this.unsaved.settle();
      await this.router.navigate(['/imports', id], { replaceUrl: true });
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
    }
  }
}
