import { language, locale } from './i18n/i18n';

export interface Money {
  amount: number;
  currency: string;
}

const names = {
  en: new Intl.DisplayNames('en', { type: 'currency' }),
  es: new Intl.DisplayNames('es-MX', { type: 'currency' }),
};

/** @param round leaves out cents that are zero, for limits and ranges */
export function formatMoney(money: Money, round = false): string {
  const written = new Intl.NumberFormat(locale(), {
    style: 'currency',
    currency: money.currency,
    ...(round ? { trailingZeroDisplay: 'stripIfInteger' } : {}),
  }).format(money.amount);
  // Alone, the sign could also mean dollars.
  return written.startsWith('$') && money.currency !== 'USD'
    ? `${written} ${money.currency}`
    : written;
}

/** An amount and the same in the currency that the owner looks at, if it had to be converted. */
export function inBoth(
  original: Money,
  converted: Money | null | undefined,
  round = false,
): { main: string; original: string | null } {
  return converted && converted.currency !== original.currency
    ? {
        main: approximately(
          round ? { ...converted, amount: Math.round(converted.amount) } : converted,
          round,
        ),
        original: formatMoney(original),
      }
    : { main: formatMoney(original), original: null };
}

export function approximately(money: Money, round = false): string {
  return `≈ ${formatMoney(money, round)}`;
}

/** With a plus or minus sign, except for zero. */
export function formatDifference(money: Money): string {
  return new Intl.NumberFormat(locale(), {
    style: 'currency',
    currency: money.currency,
    signDisplay: 'exceptZero',
  }).format(money.amount);
}

/** "EUR, Euro" */
export function currencyLabel(code: string): string {
  const name = names[language()].of(code);
  return name && name !== code ? `${code}, ${name}` : code;
}
