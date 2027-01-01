import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AcquisitionsPage } from '../../features/acquisitions/acquisitions-page';
import { Shell } from './shell';

const item = (reporting: object) => ({
  id: 'a1',
  cymbal: { id: 'c1', displayName: 'Ride', archived: false },
  source: 'EBAY',
  acquiredOn: '2026-12-01',
  total: { amount: 100, currency: 'USD' },
  reporting,
});

@Component({ imports: [Shell, AcquisitionsPage], template: '<cv-shell /><cv-acquisitions-page />' })
class Host {}

describe('the currency in the header', () => {
  it('changes what the page shows, and keeps what was paid', async () => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(Host);
    const page: HTMLElement = fixture.nativeElement;
    const answer = async (currency: string, reporting: object, cost: number) => {
      fixture.detectChanges();
      await vi.waitFor(() => {
        const asked = http.match('/api/acquisitions');
        expect(asked).toHaveLength(1);
        asked[0].flush([item(reporting)]);
      });
      http.match('/api/deliveries').forEach((each) => each.flush([]));
      http
        .match((each) => /offers|price-suggestions/.test(each.url))
        .forEach((each) => each.flush([]));
      http.match('/api/orders').forEach((each) => each.flush({ mode: 'OFF', orders: [] }));
      http
        .match('/api/currencies')
        .forEach((each) => each.flush({ reporting: currency, known: ['MXN', 'USD'] }));
      http.expectOne('/api/acquisitions/summary').flush({
        reportingCurrency: currency,
        collectionCost: cost,
        costKnown: 1,
        cymbals: 1,
        incomplete: 0,
        spentByYear: [],
        spentByCurrency: [],
        notRecorded: [],
      });
      await fixture.whenStable();
    };
    const pressed = () =>
      page.querySelector('cv-currency-switch [aria-pressed=true]')?.textContent.trim();

    const pesos = { state: 'CONVERTED', amount: { amount: 1834.5, currency: 'MXN' } };
    await answer('MXN', pesos, 1834.5);
    // Pesos with English texts, from another device or an earlier version: neither fits.
    expect(pressed()).toBeUndefined();
    expect(page.querySelector('dd')?.textContent).toContain('≈ MX$1,834.50');
    expect(page.querySelector('.amount')?.textContent).toContain('≈ MX$1,834.50');
    expect(page.querySelector('.amount .muted')?.textContent).toBe('$100.00');

    page.querySelectorAll<HTMLButtonElement>('cv-currency-switch button')[1].click();
    const sent = http.expectOne({ method: 'PUT', url: '/api/currencies/reporting' });
    expect(sent.request.body).toEqual({ currency: 'USD' });
    sent.flush(null);
    await answer('USD', { state: 'ORIGINAL', amount: { amount: 100, currency: 'USD' } }, 100);
    expect(pressed()).toBe('USD');
    expect(localStorage.getItem('cymbal-vault.language')).toBe('en');
    localStorage.removeItem('cymbal-vault.language');
    expect(page.querySelector('dd')?.textContent).toContain('$100.00');
    expect(page.textContent).not.toContain('≈');
  });
});
