export interface Money {
  amount: number;
  currency: string;
}

const names = new Intl.DisplayNames('en', { type: 'currency' });

export function formatMoney(money: Money): string {
  return new Intl.NumberFormat('en', { style: 'currency', currency: money.currency }).format(
    money.amount,
  );
}

/** With a plus or minus sign, except for zero. */
export function formatDifference(money: Money): string {
  return new Intl.NumberFormat('en', {
    style: 'currency',
    currency: money.currency,
    signDisplay: 'exceptZero',
  }).format(money.amount);
}

/** "EUR, Euro" */
export function currencyLabel(code: string): string {
  const name = names.of(code);
  return name && name !== code ? `${code}, ${name}` : code;
}
