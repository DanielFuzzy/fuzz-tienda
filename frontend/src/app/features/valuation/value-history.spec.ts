import { TestBed } from '@angular/core/testing';
import { Valuation } from './valuation.api';
import { ValueHistory } from './value-history';

const valuation = (valuedOn: string, amount: number, currency = 'EUR') =>
  ({ valuedOn, amount: { amount, currency }, reporting: { amount: null } }) as Valuation;

function render(valuations: Valuation[]): HTMLElement {
  const fixture = TestBed.createComponent(ValueHistory);
  fixture.componentRef.setInput('valuations', valuations);
  fixture.detectChanges();
  return fixture.nativeElement;
}

describe('ValueHistory', () => {
  it('connects the latest opinion of each day', () => {
    const page = render([
      valuation('2026-01-01', 300),
      valuation('2025-01-01', 200),
      valuation('2025-01-01', 999),
    ]);
    expect([...page.querySelectorAll('title')].map((each) => each.textContent)).toEqual([
      'Jan 1, 2025: €200.00',
      'Jan 1, 2026: €300.00',
    ]);
  });

  it('never draws one line through different currencies', () => {
    const page = render([valuation('2026-01-01', 300), valuation('2025-01-01', 200, 'USD')]);
    expect(page.querySelector('svg')).toBeNull();
  });
});
