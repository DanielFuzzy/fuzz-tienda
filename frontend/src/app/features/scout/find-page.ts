import { httpResource } from '@angular/common/http';
import { Component, computed, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { LocalDatePipe, TranslatePipe, localNumber, t } from '../../shared/i18n/i18n';
import { Money, formatMoney } from '../../shared/money';
import {
  CONDITIONS,
  CorrectionInput,
  FORMATS,
  OfferDetail,
  Quote,
  ScoutApi,
  safeLink,
} from './scout.api';
import { QuoteCard, withoutTotal } from './quote-card';

/** One line of the calculation: what it is, how it is worked out, and what it comes to. */
export interface Step {
  name: string;
  how: string;
  amount: string;
}

/** One limit of Estafeta Members, and whether this cymbal keeps it. */
export interface Limit {
  name: string;
  value: string;
  ok: boolean;
}

const usd = (amount: number | null | undefined) =>
  amount === null || amount === undefined ? '–' : formatMoney({ amount, currency: 'USD' });
const num = (value: number | null | undefined, digits = '1.0-2') =>
  value === null || value === undefined ? '–' : localNumber(value, digits);

/** Every step of what a cymbal costs delivered in Mexico, worked out from the rates it used. */
export function steps(q: Quote): Step[] {
  const r = q.rates;
  const found: Step[] = [];
  found.push({
    name: t(q.auction ? 'Current bid on eBay' : 'Price on eBay'),
    how: q.original
      ? t(
          '{0} converted to dollars with the rate of {1}',
          formatMoney(q.original),
          q.originalRateDate,
        )
      : t('As the listing gives it'),
    amount: usd(q.price?.amount),
  });
  found.push({
    name: t('eBay shipping to Laredo'),
    how: q.shipping
      ? q.shippingOriginal
        ? t('{0} converted to dollars', formatMoney(q.shippingOriginal))
        : t('What eBay gave for {0}', r.warehouse)
      : q.shippingFor
        ? t('eBay gave it for {0}, not for {1}, so it is left out', q.shippingFor, r.warehouse)
        : t('eBay gave none for {0}, so it is left out', r.warehouse),
    amount: q.shipping ? usd(q.shipping.amount) : t('not known'),
  });
  if (q.status !== 'QUOTED') {
    return found;
  }
  found.push({
    name: t('Texas sales tax, {0}%', num(r.salesTaxPercent)),
    how: t(
      '{0} × {1}%, on the price {2}',
      usd(q.salesTaxBase),
      num(r.salesTaxPercent),
      r.salesTaxOnShipping && q.shipping ? t('and the shipping') : t('only'),
    ),
    amount: usd(q.salesTax?.amount),
  });
  found.push({
    name: t('Volumetric weight'),
    how: t(
      '{0} × {1} × {2} cm / {3}',
      num(q.box?.length, '1.0-1'),
      num(q.box?.width, '1.0-1'),
      num(q.box?.height, '1.0-1'),
      num(r.volumetricDivisor, '1.0-0'),
    ),
    amount: t('{0} kg', num(q.volumetricKilos)),
  });
  found.push({
    name: t('Weight that counts'),
    how:
      q.grams === null
        ? t('No real weight is known, so the volumetric weight counts')
        : t(
            'The larger of {0} kg real and {1} kg volumetric',
            num(q.realKilos),
            num(q.volumetricKilos),
          ),
    amount: t('{0} kg', num(q.chargeableKilos)),
  });
  found.push({
    name: t("Estafeta's fee, with delivery in Mexico"),
    how: t(
      '{0} for goods {1}, and {2} × {3} for the kilos above {4}',
      usd(q.feeBase),
      (q.price?.amount ?? 0) <= r.lowFeeUpTo
        ? t('up to {0}', usd(r.lowFeeUpTo))
        : t('above {0}', usd(r.lowFeeUpTo)),
      num(q.extraKilos, '1.0-0'),
      usd(r.perKilo),
      num(r.kilosIncluded, '1.0-0'),
    ),
    amount: usd(q.fee?.amount),
  });
  found.push({
    name: t('Mexican import tax, {0}%', num(q.importTaxPercent, '1.0-1')),
    how: t(
      '{0} × {1}%, because {2}',
      usd(q.price?.amount),
      num(q.importTaxPercent, '1.0-1'),
      importReason(q),
    ),
    amount: usd(q.importTax?.amount),
  });
  found.push({
    name: t('IVA on the fee'),
    how: t('{0} × {1}%', usd(q.fee?.amount), num(r.ivaPercent)),
    amount: usd(q.iva?.amount),
  });
  found.push({
    name: t('Total'),
    how: q.withoutShipping
      ? t('The sum of the lines above, without shipping')
      : t('The sum of the lines above'),
    amount: usd(q.total?.amount),
  });
  return found;
}

function importReason(q: Quote): string {
  const r = q.rates;
  if (!q.madeIn) {
    return t('where it was made is not known');
  }
  if (!r.northAmerica.includes(q.madeIn)) {
    return t('it was made in {0}, outside the United States and Canada', q.madeIn);
  }
  const price = q.price?.amount ?? 0;
  if (price <= r.taxFreeUpTo) {
    return t('it was made in {0} and costs up to {1}', q.madeIn, usd(r.taxFreeUpTo));
  }
  return price <= r.lowerImportTaxUpTo
    ? t('it was made in {0} and costs up to {1}', q.madeIn, usd(r.lowerImportTaxUpTo))
    : t('it was made in {0} and costs more than {1}', q.madeIn, usd(r.lowerImportTaxUpTo));
}

/** Estafeta Members' limits, with what this cymbal comes to. */
export function limits(q: Quote): Limit[] {
  const r = q.rates;
  const price = q.price?.amount ?? 0;
  const found: Limit[] = [
    {
      name: t('Value of the goods up to {0}', usd(r.mostValue)),
      value: usd(price),
      ok: price <= r.mostValue,
    },
  ];
  if (q.realKilos !== null) {
    found.push({
      name: t('Weight up to {0} kg', num(r.mostKilos, '1.0-0')),
      value: t('{0} kg', num(q.realKilos)),
      ok: q.realKilos <= r.mostKilos,
    });
  }
  if (q.longestCm !== null && q.girthCm !== null) {
    found.push(
      {
        name: t('Longest side up to {0} cm', num(r.longestCm, '1.0-0')),
        value: t('{0} cm', num(q.longestCm, '1.0-1')),
        ok: q.longestCm <= r.longestCm,
      },
      {
        name: t(
          'Girth up to {0} cm, the longest side and twice each other',
          num(r.mostGirthCm, '1.0-0'),
        ),
        value: t('{0} cm', num(q.girthCm, '1.0-1')),
        ok: q.girthCm <= r.mostGirthCm,
      },
    );
  }
  return found;
}

/** What to be sure of before the purchase, from what the quote could only estimate. */
export function checks(q: Quote): { text: string; ok: boolean }[] {
  return [
    {
      text: q.shipping
        ? t('eBay gave the shipping to Laredo.')
        : t('The shipping to Laredo is not known. Check it again, or ask the seller.'),
      ok: !!q.shipping,
    },
    {
      text: q.madeIn
        ? t('You said where it was made: {0}.', q.madeIn)
        : t('Where it was made is not known, so the higher import tax counts. Ask the seller.'),
      ok: !!q.madeIn,
    },
    {
      text:
        q.diameterFrom === 'OWNER'
          ? t('You gave the diameter.')
          : t('The diameter was read, not given by you. Compare it with the listing.'),
      ok: q.diameterFrom === 'OWNER',
    },
    {
      text:
        q.gramsFrom === 'OWNER'
          ? t('You gave the weight.')
          : t('The weight is estimated. It only matters when it is above the volumetric weight.'),
      ok: q.gramsFrom === 'OWNER' || (q.realKilos ?? 0) < (q.volumetricKilos ?? 0),
    },
    ...(q.auction
      ? [{ text: t('It is an auction: the total uses the current bid and will go up.'), ok: false }]
      : []),
    ...(q.outsideUs
      ? [
          {
            text: t(
              'The item is in {0}, so the United States may charge import duties.',
              q.itemCountry,
            ),
            ok: false,
          },
        ]
      : []),
  ];
}

/**
 * One find of Gear Scout on a page of its own, with every step of what it costs delivered in
 * Mexico, so that the owner can check the calculation before buying.
 */
@Component({
  selector: 'cv-find-page',
  imports: [LocalDatePipe, QuoteCard, RouterLink, TranslatePipe],
  templateUrl: './find-page.html',
  styleUrl: './find-page.scss',
})
export class FindPage {
  private readonly api = inject(ScoutApi);

  readonly id = input.required<string>();

  protected readonly detail = httpResource<OfferDetail>(
    () => `/api/marketwatch/opportunities/${this.id()}`,
  );
  protected readonly offer = computed(() => this.detail.value()?.offer ?? null);
  protected readonly quote = computed(() => this.offer()?.quote ?? null);
  protected readonly steps = computed(() => (this.quote() ? steps(this.quote()!) : []));
  protected readonly limits = computed(() => (this.quote() ? limits(this.quote()!) : []));
  protected readonly checks = computed(() => (this.quote() ? checks(this.quote()!) : []));
  protected readonly missing = computed(() => (this.quote() ? withoutTotal(this.quote()!) : null));
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly conditions = CONDITIONS;
  protected readonly formats = FORMATS;
  protected readonly safeLink = safeLink;
  protected readonly formatMoney = formatMoney;
  protected readonly describeError = describeError;

  protected money(amount: Money | null): string {
    return amount ? formatMoney(amount) : '–';
  }

  protected async correct(correction: CorrectionInput): Promise<void> {
    const offer = this.offer();
    if (!offer) {
      return;
    }
    await this.act(() => this.api.correct(offer, correction));
  }

  protected async refresh(): Promise<void> {
    const offer = this.offer();
    if (!offer) {
      return;
    }
    await this.act(() => this.api.refresh(offer));
  }

  private async act(step: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await step();
      this.detail.reload();
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
    }
  }
}
