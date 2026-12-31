import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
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

  it('adds up only what can be bought, and checkout only says it is coming', async () => {
    await signedIn([], [CRASH, RIDE, HAT]);
    const harness = await RouterTestingHarness.create();
    const page = harness.routeNativeElement!;
    const shown = harness.navigateByUrl('/catalogo/carrito');
    await settle();
    http
      .expectOne('/api/showroom/cymbals')
      .flush([
        exhibit(CRASH, { price: { amount: 2500, currency: 'MXN' } }),
        exhibit(RIDE, { price: { amount: 4000, currency: 'MXN' } }),
        exhibit(HAT, { availability: 'SOLD', price: null }),
      ]);
    await shown;
    harness.detectChanges();
    await settle();
    harness.detectChanges();

    const text = page.textContent!.replace(/\s+/g, ' ');
    expect(text).toContain('It can no longer be bought.');
    expect(text).toContain('2 cymbals');
    expect(text).toMatch(/Total \$6,500\.00 MXN/);

    const buttons = [...page.querySelectorAll('button')];
    buttons.find((each) => each.textContent!.includes('Proceed to checkout'))!.click();
    harness.detectChanges();
    expect(page.textContent).toContain('Paying online is coming soon.');
    http.expectNone(() => true);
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
