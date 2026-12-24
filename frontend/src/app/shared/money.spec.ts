import { currencyLabel, formatMoney } from './money';

describe('money', () => {
  it('uses the decimals of the currency', () => {
    expect(formatMoney({ amount: 1234.5, currency: 'EUR' })).toBe('€1,234.50');
    expect(formatMoney({ amount: 15573, currency: 'JPY' })).toBe('¥15,573');
    expect(currencyLabel('EUR')).toBe('EUR, Euro');
  });
});
