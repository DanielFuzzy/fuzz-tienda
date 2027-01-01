import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { useLanguage } from '../../shared/i18n/i18n';
import { CartPage } from './cart-page';
import { ShopLists } from './shop-lists';
import { Exhibit } from './showroom.api';

describe('CartPage', () => {
  const exhibit = (id: string, more: Partial<Exhibit> = {}): Exhibit => ({
    id,
    manufacturer: 'Zildjian',
    productLine: 'K',
    model: `Crash ${id}`,
    type: 'CRASH',
    diameterInches: 18,
    grade: 'GOOD',
    availability: 'AVAILABLE_FOR_PURCHASE',
    price: { amount: 1500, currency: 'MXN' },
    recency: 1,
    cutOut: false,
    photo: null,
    ...more,
  });

  async function open(all: Exhibit[], available: boolean): Promise<HTMLElement> {
    await useLanguage('en');
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        {
          provide: ShopLists,
          useValue: {
            signedIn: signal(true),
            cart: signal(all.map((each) => each.id)),
            error: signal(false),
            isBusy: () => false,
            load: () => Promise.resolve(),
          },
        },
      ],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(CartPage);
    fixture.detectChanges();
    http.expectOne('/api/showroom/cymbals').flush(all);
    http
      .expectOne('/api/me/checkout')
      .flush({ available, test: false, taxIncluded: false, openCymbals: [], ownPrices: [] });
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(fixture.nativeElement.querySelector('.summary .notice, .summary button')).toBeTruthy();
    });
    http
      .match('/api/showroom/contact')
      .forEach((each) => each.flush({ whatsapp: '5215550001111', messenger: null }));
    http.match('/api/showroom/gifts').forEach((each) => each.flush([]));
    await fixture.whenStable();
    return fixture.nativeElement;
  }
  const contact = (page: HTMLElement) =>
    page.querySelector<HTMLAnchorElement>('cv-contact-buttons a');

  it('leads to the shop when nothing can be paid here, with what can be bought', async () => {
    const page = await open(
      [exhibit('a'), exhibit('b'), exhibit('c', { availability: 'SOLD' })],
      false,
    );
    expect(new URL(contact(page)!.href).searchParams.get('text')).toBe(
      [
        "Hi, I'm interested in these cymbals. Could you tell me more?",
        `Zildjian K Crash a, 18″: ${location.origin}/catalogo/a`,
        `Zildjian K Crash b, 18″: ${location.origin}/catalogo/b`,
      ].join('\n'),
    );
  });

  it('does not compete with paying, except for what has no price', async () => {
    expect(contact(await open([exhibit('a')], true))).toBeNull();
    TestBed.resetTestingModule();
    expect(contact(await open([exhibit('a', { price: null })], true))).not.toBeNull();
  });

  it('draws a cymbal without a picture, and names it only once', async () => {
    const page = await open([exhibit('a')], true);
    const picture = page.querySelector('.picture')!;
    expect(picture.querySelector('cv-disc')).not.toBeNull();
    expect(picture.getAttribute('aria-hidden')).toBe('true');
  });
});
