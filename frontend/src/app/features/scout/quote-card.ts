import { Component, computed, input, output, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { LocalDatePipe, LocalNumberPipe, TranslatePipe, t } from '../../shared/i18n/i18n';
import { approximately, formatMoney } from '../../shared/money';
import { CYMBAL_TYPES } from '../collection/collection.api';
import { FindProfit } from './find-profit';
import { OwnPriceForm } from './own-price';
import { CorrectionInput, Offer, Quote } from './scout.api';

const number = (value: string) => (value.trim() === '' ? null : Number(value));

/** The sentence about a quote that has no total, or null when it has one. */
export function withoutTotal(quote: Quote): string | null {
  switch (quote.status) {
    case 'QUOTED':
      return null;
    case 'NEEDS_DIAMETER':
      return t('Give the diameter to see what it costs delivered in Mexico.');
    case 'NO_RATE':
      return t(
        'There is no rate of the day for {0}, so there is no total yet.',
        quote.original?.currency,
      );
    case 'ASK_ESTAFETA':
      return t(
        'Worth more than Estafeta Members takes, so it is a formal import. Ask Estafeta for a quote instead.',
      );
    case 'TOO_HEAVY':
      return t('Heavier than Estafeta Members takes. Ask Estafeta instead.');
    case 'TOO_LARGE':
      return t('Larger than Estafeta Members takes. Ask Estafeta instead.');
  }
}

/**
 * What a cymbal of Gear Scout costs delivered in Mexico, imported with Estafeta, with its parts and
 * what is only estimated. The owner can correct the estimates, and the total follows.
 */
@Component({
  selector: 'cv-quote-card',
  imports: [FindProfit, LocalDatePipe, LocalNumberPipe, OwnPriceForm, RouterLink, TranslatePipe],
  templateUrl: './quote-card.html',
  styleUrl: './quote-card.scss',
})
export class QuoteCard {
  readonly offer = input.required<Offer>();
  readonly busy = input(false);
  /** Whether to link to the page with every step, which it is not on already. */
  readonly link = input(true);
  readonly corrected = output<CorrectionInput>();

  protected readonly quote = computed(() => this.offer().quote!);
  protected readonly types = CYMBAL_TYPES;
  protected readonly formatMoney = formatMoney;
  protected readonly approximately = approximately;
  protected readonly round = Math.round;
  protected readonly correcting = signal(false);
  protected readonly missing = computed(() => withoutTotal(this.quote()));
  protected readonly estimated = computed(() => {
    const q = this.quote();
    return (
      q.diameterFrom !== 'OWNER' ||
      q.gramsFrom === 'ESTIMATE' ||
      q.boxFrom === 'DIAMETER' ||
      q.madeIn === null
    );
  });

  protected money(amount: { amount: number; currency: string } | null): string {
    return amount ? formatMoney(amount) : '–';
  }

  protected save(
    diameter: string,
    grams: string,
    length: string,
    width: string,
    height: string,
    madeIn: string,
  ): void {
    this.corrected.emit({
      diameterInches: number(diameter),
      grams: number(grams),
      boxLength: number(length),
      boxWidth: number(width),
      boxHeight: number(height),
      madeIn: madeIn.trim() === '' ? null : madeIn.trim().toUpperCase(),
    });
    this.correcting.set(false);
  }

  protected reset(): void {
    this.corrected.emit({
      diameterInches: null,
      grams: null,
      boxLength: null,
      boxWidth: null,
      boxHeight: null,
      madeIn: null,
    });
    this.correcting.set(false);
  }
}
