import { currencyLabel, formatMoney, inBoth } from './money';

describe('money', () => {
  it('uses the decimals of the currency', () => {
    expect(formatMoney({ amount: 1234.5, currency: 'EUR' })).toBe('€1,234.50');
    expect(formatMoney({ amount: 15573, currency: 'JPY' })).toBe('¥15,573');
    expect(currencyLabel('EUR')).toBe('EUR, Euro');
  });

  it('puts the chosen currency first and keeps the original', () => {
    const paid = { amount: 100, currency: 'USD' };
    const pesos = { amount: 1834.56, currency: 'MXN' };
    expect(inBoth(paid, pesos)).toEqual({ main: '≈ MX$1,834.56', original: '$100.00' });
    expect(inBoth(paid, pesos, true).main).toBe('≈ MX$1,835');
    // Paid in the chosen currency, or no rate yet.
    expect(inBoth(paid, paid)).toEqual({ main: '$100.00', original: null });
    expect(inBoth(paid, null)).toEqual({ main: '$100.00', original: null });
  });
});
