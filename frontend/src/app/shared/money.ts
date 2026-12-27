import { language } from './i18n/i18n';

export interface Money {
  amount: number;
  currency: string;
}

const names = {
  en: new Intl.DisplayNames('en', { type: 'currency' }),
  es: new Intl.DisplayNames('es', { type: 'currency' }),
};

/** @param round leaves out cents that are zero, for limits and ranges */
export function formatMoney(money: Money, round = false): string {
  return new Intl.NumberFormat(language(), {
    style: 'currency',
    currency: money.currency,
    ...(round ? { trailingZeroDisplay: 'stripIfInteger' } : {}),
  }).format(money.amount);
}

/** With a plus or minus sign, except for zero. */
export function formatDifference(money: Money): string {
  return new Intl.NumberFormat(language(), {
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
