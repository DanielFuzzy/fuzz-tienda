import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { leaving } from '../../shared/leave';
import { CheckoutState } from '../orders/orders.api';
import { CartPage } from './cart-page';
import { FavoritesPage } from './favorites-page';
import { Exhibit } from './showroom.api';
import { ShopLists } from './shop-lists';

const CRASH = '00000000-0000-0000-0000-0000000000c1';
const RIDE = '00000000-0000-0000-0000-0000000000a2';
const HAT = '00000000-0000-0000-0000-0000000000b3';

const exhibit = (id: string, more: Partial<Exhibit> = {}): Exhibit => ({
  id,
  manufacturer: 'Zildjian',
  productLine: 'K',
  model: `Model ${id.slice(-2)}`,
  type: 'CRASH',
  diameterInches: 18,
  grade: 'GOOD',
  availability: 'AVAILABLE_FOR_PURCHASE',
  price: { amount: 1000, currency: 'MXN' },
  recency: 1,
  cutOut: false,
  photo: null,
  ...more,
});

const session = (authenticated: boolean) => ({
  authenticated,
  username: authenticated ? 'ana@example.com' : null,
  name: authenticated ? 'Ana' : null,
  email: authenticated ? 'ana@example.com' : null,
  role: authenticated ? 'client' : null,
  owner: false,
  emailVerified: false,
});

const entries = (...ids: string[]) =>
  ids.map((cymbalId) => ({ cymbalId, addedAt: '2026-12-31T12:00:00Z' }));

describe('ShopLists', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    sessionStorage.clear();
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter(
          [
            { path: 'catalogo/favoritos', component: FavoritesPage },
            { path: 'catalogo/carrito', component: CartPage },
            { path: 'login', children: [] },
          ],
          withComponentInputBinding(),
        ),
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  const settle = async () => {
    for (let i = 0; i < 5; i++) {
      await Promise.resolve();
      TestBed.tick();
    }
  };

  async function signedIn(favorites: string[], cart: string[]): Promise<ShopLists> {
    const lists = TestBed.inject(ShopLists);
    TestBed.tick();
    http.expectOne('/api/auth/session').flush(session(true));
    await settle();
    http.match('/api/me/favorites').forEach((each) => each.flush(entries(...favorites)));
    http.match('/api/me/cart').forEach((each) => each.flush(entries(...cart)));
    await settle();
    return lists;
  }

  it('loads the lists of a client and changes them on a tap', async () => {
    const lists = await signedIn([RIDE], [CRASH]);
    expect(lists.signedIn()).toBe(true);
    expect([...lists.favorites()]).toEqual([RIDE]);
    expect(lists.cart()).toEqual([CRASH]);

    const added = lists.toggle('favorites', CRASH);
    expect(lists.has('favorites', CRASH)).toBe(true);
    http.expectOne({ method: 'PUT', url: `/api/me/favorites/${CRASH}` }).flush(null);
    await added;

    const removed = lists.toggle('favorites', RIDE);
    http.expectOne({ method: 'DELETE', url: `/api/me/favorites/${RIDE}` }).flush(null);
    await removed;
    expect([...lists.favorites()]).toEqual([CRASH]);
  });

  it('puts a list back as it was when the server says no', async () => {
    const lists = await signedIn([], []);
    const added = lists.add('cart', CRASH);
    expect(lists.has('cart', CRASH)).toBe(true);
    const refused = http.expectOne({ method: 'PUT', url: `/api/me/cart/${CRASH}` });
    refused.flush({ code: 'list_full' }, { status: 422, statusText: 'Unprocessable' });
    await added;
    expect(lists.has('cart', CRASH)).toBe(false);
    expect(lists.error()).toBe(true);
  });

  it('sends a visitor to sign in, and adds the cymbal once they are back', async () => {
    const lists = TestBed.inject(ShopLists);
    TestBed.tick();
    http.expectOne('/api/auth/session').flush(session(false));
    await settle();

    await lists.add('favorites', CRASH);
    const router = TestBed.inject(Router);
    expect(router.url).toMatch(/^\/login\?returnTo=.*&para=favoritos$/);
    http.expectNone({ method: 'PUT' });

    // Signing in asks for the session again, which the lists follow.
    const { AuthService } = await import('../../core/auth/auth.service');
    const signIn = TestBed.inject(AuthService).refresh();
    http.expectOne('/api/auth/session').flush(session(true));
    await signIn;
    await settle();
    http.match('/api/me/favorites').forEach((each) => each.flush([]));
    http.match('/api/me/cart').forEach((each) => each.flush([]));
    await settle();
    http.expectOne({ method: 'PUT', url: `/api/me/favorites/${CRASH}` }).flush(null);
    await settle();
    expect(lists.has('favorites', CRASH)).toBe(true);
    expect(sessionStorage.length).toBe(0);
  });

  const cart = async (
    ids: string[],
    exhibits: Exhibit[],
    state: Partial<CheckoutState> = {},
  ): Promise<{ page: HTMLElement; show: () => Promise<string>; pay: () => HTMLButtonElement }> => {
    await signedIn([], ids);
    const fixture = TestBed.createComponent(CartPage);
    const page = fixture.nativeElement as HTMLElement;
    const show = async () => {
      await settle();
      fixture.detectChanges();
      return page.textContent!.replace(/\s+/g, ' ');
    };
    fixture.detectChanges();
    await settle();
    http.expectOne('/api/showroom/cymbals').flush(exhibits);
    http.expectOne('/api/me/checkout').flush({
      available: true,
      test: false,
      asksForAddress: true,
      taxIncluded: false,
      openCymbals: [],
      ownPrices: [],
      ...state,
    });
    await show();
    const pay = () =>
      [...page.querySelectorAll('button')].find((each) =>
        /Proceed to checkout|One moment/.test(each.textContent!),
      )!;
    return { page, show, pay };
  };

  it('adds up only what can be bought, and asks to remove the rest before paying', async () => {
    const { show, pay } = await cart(
      [CRASH, RIDE, HAT],
      [
        exhibit(CRASH, { price: { amount: 2500, currency: 'MXN' } }),
        exhibit(RIDE, { price: { amount: 4000, currency: 'MXN' } }),
        exhibit(HAT, { availability: 'SOLD', price: null }),
      ],
    );
    const text = await show();
    expect(text).toContain('It can no longer be bought.');
    expect(text).toContain('2 cymbals');
    expect(text).toMatch(/Total ?MX\$6,500\.00/);
    expect(text).toContain('Remove what can’t be bought online to go on.');
    expect(pay().disabled).toBe(true);
  });

  it('goes to Stripe once, with the exact charge and what it leaves out in sight', async () => {
    const left = vi.spyOn(leaving, 'to').mockImplementation(() => undefined);
    const { show, pay } = await cart(
      [CRASH],
      [
        exhibit(CRASH, {
          price: {
            amount: 1800,
            currency: 'MXN',
            converted: [{ amount: 97.3, currency: 'USD', rateDate: '2026-12-31' }],
          } as Exhibit['price'],
        }),
      ],
    );
    const text = await show();
    expect(text).toMatch(/Total ?≈ \$97/);
    expect(text).toMatch(/You pay now ?MX\$1,800\.00/);
    expect(text).toContain('Shipping is not included');
    pay().click();
    pay().click();
    await show();
    expect(pay().disabled).toBe(true);
    http
      .expectOne({ method: 'POST', url: '/api/me/checkout' })
      .flush({ url: 'https://checkout.stripe.test/1' });
    await show();
    expect(left).toHaveBeenCalledExactlyOnceWith('https://checkout.stripe.test/1');
    expect(pay().disabled).toBe(true);
    left.mockRestore();
  });

  it('never adds up different currencies as one charge', async () => {
    const { show, pay } = await cart(
      [CRASH, RIDE],
      [
        exhibit(CRASH, { price: { amount: 2500, currency: 'MXN' } }),
        exhibit(RIDE, { price: { amount: 100, currency: 'USD' } }),
      ],
    );
    const text = await show();
    expect(text).toContain('prices in different currencies');
    expect(text).not.toContain('You pay now');
    expect(pay().disabled).toBe(true);
  });

  it('lets go on with a payment that is already open, though others see it reserved', async () => {
    const { page, show, pay } = await cart(
      [CRASH],
      [exhibit(CRASH, { availability: 'RESERVED', price: null })],
      {
        openCymbals: [CRASH],
        ownPrices: [{ cymbalId: CRASH, price: { amount: 950, currency: 'MXN' }, agreed: false }],
      },
    );
    const text = await show();
    expect(text).toContain('reserved for you while you pay');
    expect(text).toMatch(/You pay now ?MX\$950\.00/);
    expect(text).not.toContain('It can no longer be bought.');
    expect(pay().disabled).toBe(false);
    [...page.querySelectorAll('button')]
      .find((each) => each.textContent!.includes('Don’t buy them for now'))!
      .click();
    http.expectOne({ method: 'DELETE', url: '/api/me/checkout' }).flush(null);
  });

  it('says plainly when nobody can pay online', async () => {
    const { show, pay } = await cart([CRASH], [exhibit(CRASH)], { available: false });
    expect(await show()).toContain('Paying online is not available yet.');
    expect(pay()).toBeUndefined();
  });

  it('asks a visitor on the favorites page to sign in', async () => {
    TestBed.inject(ShopLists);
    TestBed.tick();
    http.expectOne('/api/auth/session').flush(session(false));
    await settle();
    const harness = await RouterTestingHarness.create('/catalogo/favoritos');
    harness.detectChanges();
    const text = harness.routeNativeElement!.textContent;
    expect(text).toContain('Sign in to keep your favorite cymbals here.');
    http.expectNone('/api/showroom/cymbals');
  });
});
