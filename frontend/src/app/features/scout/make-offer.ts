import { httpResource } from '@angular/common/http';
import { Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { LocalDatePipe, TranslatePipe, t } from '../../shared/i18n/i18n';
import { formatMoney } from '../../shared/money';
import type { KnownDraft, Prospect } from '../pricing/pricing.api';
import { OwnPrices } from './own-prices';
import { Offer, Quote, ScoutApi, safeLink } from './scout.api';

const STILL_TYPING = 400;
/** A seller is unlikely to take less than this part of what they ask. */
const LEAST_PART = 0.5;

/** Amounts worth trying, the suggested one first. In the currency of the listing. */
export function amountsToOffer(offer: Offer): number[] {
  const asked = offer.price?.amount ?? 0;
  const free = offer.price?.currency === 'USD' ? (offer.quote?.rates.taxFreeUpTo ?? null) : null;
  const cheap = free !== null && asked > free && free >= asked * LEAST_PART ? [free] : [];
  const parts = [0.8, 0.9].map((part) => Math.floor(asked * part));
  return [...new Set([...cheap, ...parts])].filter((each) => each > 0 && each < asked);
}

/**
 * Helps the owner make an offer to a seller who takes them. The app works out what it would cost,
 * copies the amount and opens the listing. The owner sends the offer there and says so here: the
 * app itself never sends, buys or commits to anything (ADR 0070).
 */
@Component({
  selector: 'cv-make-offer',
  imports: [LocalDatePipe, RouterLink, TranslatePipe],
  templateUrl: './make-offer.html',
  styleUrl: './make-offer.scss',
})
export class MakeOffer {
  private readonly api = inject(ScoutApi);
  private readonly own = inject(OwnPrices);

  readonly offer = input.required<Offer>();
  readonly changed = output<Offer>();

  protected readonly open = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly copied = signal<string | null>(null);

  protected readonly sent = computed(() => this.offer().proposal);
  protected readonly possible = computed(() => {
    const { hidden, availability, buyingFormats, price, state } = this.offer();
    return (
      !hidden &&
      availability !== 'ENDED' &&
      state !== 'PURCHASED' &&
      price !== null &&
      buyingFormats.includes('BEST_OFFER')
    );
  });
  protected readonly link = computed(() => safeLink(this.offer().url));
  protected readonly choices = computed(() => amountsToOffer(this.offer()));

  /** What the owner typed or chose, or null for the suggested amount. */
  protected readonly typed = signal<string | null>(null);
  protected readonly shown = computed(() => this.typed() ?? String(this.choices()[0] ?? ''));
  protected readonly amount = computed(() => {
    const amount = Number(this.shown());
    const cents = Math.abs(amount * 100 - Math.round(amount * 100)) < 1e-6;
    return amount > 0 && cents && amount < (this.offer().price?.amount ?? 0) ? amount : null;
  });

  private readonly settled = signal<number | null>(null);
  private readonly quoted = httpResource<Quote>(() => {
    const price = this.settled();
    return this.open() && price !== null && this.offer().quote
      ? { url: `/api/marketwatch/opportunities/${this.offer().id}/quote`, params: { price } }
      : undefined;
  });
  /** Only what belongs to the amount in the field. */
  protected readonly quote = computed(() =>
    this.settled() === this.amount() && this.quoted.hasValue() ? this.quoted.value() : null,
  );
  protected readonly failed = computed(() => {
    const error = this.quoted.error();
    return error ? describeError(error) : null;
  });
  protected readonly saved = computed(() => {
    const asked = this.offer().quote?.totalInPesos?.amount;
    const now = this.quote()?.totalInPesos?.amount;
    return asked !== undefined && now !== undefined && asked > now ? asked - now : null;
  });
  protected readonly taxFree = computed(
    () => this.quote()?.importTax?.amount === 0 && (this.offer().quote?.importTax?.amount ?? 0) > 0,
  );

  /** The owner's own price for this find, or else the one estimated before, if there is one. */
  private readonly known = httpResource<KnownDraft>(() =>
    this.open() && this.offer().quote?.totalInPesos
      ? `/api/draft-prices/${this.offer().id}`
      : undefined,
  );
  protected readonly estimated = computed(
    () =>
      this.own.of(this.offer().id)?.price ??
      this.api.estimates()[this.offer().id] ??
      (this.known.hasValue() ? (this.known.value().price?.suggestion.price ?? null) : null),
  );
  protected readonly unestimated = computed(
    () => this.known.hasValue() && this.estimated() === null,
  );
  private readonly prospect = httpResource<Prospect>(() => {
    const cost = this.quote()?.totalInPesos?.amount;
    const price = this.estimated();
    return cost !== undefined && price !== null
      ? { url: '/api/pricing/markets/MEXICO/profit', params: { cost, price } }
      : undefined;
  });
  protected readonly profit = computed(() => {
    const profit = this.prospect.hasValue() ? this.prospect.value().profits[0] : undefined;
    return profit ? (profit.net ?? profit.gross) : null;
  });

  constructor() {
    effect((onCleanup) => {
      const amount = this.amount();
      const timer = setTimeout(
        () => this.settled.set(amount),
        this.typed() === null ? 0 : STILL_TYPING,
      );
      onCleanup(() => clearTimeout(timer));
    });
  }

  protected inListing(amount: number): string {
    return formatMoney({ amount, currency: this.offer().price!.currency }, true);
  }

  protected readonly formatMoney = formatMoney;

  protected pesos(amount: number): string {
    return formatMoney({ amount: Math.round(amount), currency: 'MXN' }, true);
  }

  /** The listing opens by the link itself, so a refused clipboard stops nothing. */
  protected async copy(): Promise<void> {
    const amount = this.amount()!;
    try {
      await navigator.clipboard.writeText(String(amount));
      this.copied.set(t('{0} is copied. Paste it as your offer.', this.inListing(amount)));
    } catch {
      this.copied.set(t('It couldn’t be copied. Type {0} as your offer.', this.inListing(amount)));
    }
  }

  protected again(): void {
    this.typed.set(null);
    this.copied.set(null);
    this.open.set(true);
  }

  protected async send(): Promise<void> {
    const amount = this.amount();
    if (amount !== null && (await this.act(() => this.api.propose(this.offer(), amount)))) {
      this.open.set(false);
      this.copied.set(null);
    }
  }

  protected answer(accepted: boolean): Promise<boolean> {
    return this.act(() => this.api.answerProposal(this.offer(), accepted));
  }

  protected withdraw(): Promise<boolean> {
    return this.act(() => this.api.withdrawProposal(this.offer()));
  }

  private async act(step: () => Promise<Offer>): Promise<boolean> {
    this.busy.set(true);
    this.error.set(null);
    try {
      this.changed.emit(await step());
      return true;
    } catch (error) {
      this.error.set(describeError(error));
      return false;
    } finally {
      this.busy.set(false);
    }
  }
}
