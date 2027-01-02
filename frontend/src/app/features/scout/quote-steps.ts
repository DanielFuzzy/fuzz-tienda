import { Component, computed, input } from '@angular/core';
import { LocalDatePipe, TranslatePipe, localNumber, t } from '../../shared/i18n/i18n';
import { Money, approximately, formatMoney } from '../../shared/money';
import { withoutTotal } from './quote-card';
import { Quote } from './scout.api';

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

/** Estafeta's address is in the United States, so that is what counts when nothing else is known. */
const sentFrom = (q: Quote) => q.itemCountry ?? 'US';

function importReason(q: Quote): string {
  const r = q.rates;
  if (!q.madeIn) {
    const price = q.price?.amount ?? 0;
    if (q.importTaxPercent === r.otherImportTaxPercent) {
      return t('it is sent from outside the United States and Canada');
    }
    return price <= r.taxFreeUpTo
      ? t('it costs up to {0}', usd(r.taxFreeUpTo))
      : price <= r.lowerImportTaxUpTo
        ? t('it is sent from {0} and costs up to {1}', sentFrom(q), usd(r.lowerImportTaxUpTo))
        : t('it is sent from {0} and costs more than {1}', sentFrom(q), usd(r.lowerImportTaxUpTo));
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
        ? q.madeInFrom === 'TITLE'
          ? t('The title says that it was made in {0}.', q.madeIn)
          : t('You said where it was made: {0}.', q.madeIn)
        : q.importTaxPercent !== q.rates.otherImportTaxPercent
          ? t(
              'Where it was made is not known. If not in the United States or Canada, the import tax could be {0}%: {1} more.',
              q.rates.otherImportTaxPercent,
              usd(
                ((q.price?.amount ?? 0) *
                  (q.rates.otherImportTaxPercent - (q.importTaxPercent ?? 0))) /
                  100,
              ),
            )
          : t(
              'It is sent from outside the United States and Canada, so the higher import tax counts.',
            ),
      ok: !!q.madeIn,
    },
    {
      text:
        q.diameterFrom === 'OWNER'
          ? t('You gave the diameter.')
          : t('Compare the diameter with the listing. It was not given by you.'),
      ok: q.diameterFrom === 'OWNER',
    },
    {
      text:
        q.gramsFrom === 'OWNER'
          ? t('You gave the weight.')
          : (q.realKilos ?? 0) < (q.volumetricKilos ?? 0)
            ? t('The weight is estimated, but the size of the box decides the fee.')
            : t('The weight is estimated, and it changes the fee.'),
      ok: q.gramsFrom === 'OWNER' || (q.realKilos ?? 0) < (q.volumetricKilos ?? 0),
    },
    ...(q.auction
      ? [{ text: t('It is an auction, so the total will go up with each bid.'), ok: false }]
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

/** What goes to whom: eBay with the purchase, and Estafeta before the border. */
export function payments(q: Quote): { ebay: Money; estafeta: Money } | null {
  if (!q.total) {
    return null;
  }
  const sum = (...parts: (Money | null)[]): Money => ({
    amount: parts.reduce((cents, part) => cents + Math.round((part?.amount ?? 0) * 100), 0) / 100,
    currency: 'USD',
  });
  return {
    ebay: sum(q.price, q.shipping, q.salesTax),
    estafeta: sum(q.fee, q.importTax, q.iva),
  };
}

/**
 * How a cymbal comes to Mexico, drawn as its route with what is paid at each stop, and what to
 * check before buying. Each line with its formula, the limits and the assumptions are folded away.
 */
@Component({
  selector: 'cv-quote-steps',
  imports: [LocalDatePipe, TranslatePipe],
  templateUrl: './quote-steps.html',
  styleUrl: './quote-steps.scss',
})
export class QuoteSteps {
  readonly quote = input.required<Quote>();

  protected readonly steps = computed(() => steps(this.quote()));
  protected readonly limits = computed(() => limits(this.quote()));
  protected readonly payments = computed(() => payments(this.quote()));
  /** What is open or broken comes first. What is in order can stay folded. */
  protected readonly watch = computed(() => [
    ...this.limits()
      .filter((each) => !each.ok)
      .map((each) => `${each.name}: ${each.value}`),
    ...checks(this.quote())
      .filter((each) => !each.ok)
      .map((each) => each.text),
  ]);
  protected readonly sure = computed(() => checks(this.quote()).filter((each) => each.ok));
  protected readonly missing = computed(() => withoutTotal(this.quote()));
  protected readonly formatMoney = formatMoney;
  protected readonly approximately = approximately;
  protected readonly round = Math.round;

  protected money(amount: Money | null): string {
    return amount ? formatMoney(amount) : '–';
  }
}
