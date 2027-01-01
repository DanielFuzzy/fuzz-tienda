import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { DeliveriesApi } from './features/deliveries/deliveries.api';
import { Todo } from './features/todo/todo';
import { routes } from './app.routes';
import { sessionExpiryInterceptor } from './core/auth/session-expiry.interceptor';

describe('access to the application', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter(routes, withComponentInputBinding()),
        provideHttpClient(withInterceptors([sessionExpiryInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  type Who = boolean | 'client' | 'admin';

  /** true is the owner, an admin with the owner flag. */
  async function open(url: string, who: Who): Promise<RouterTestingHarness> {
    const harness = await RouterTestingHarness.create();
    const navigation = harness.navigateByUrl(url);
    const authenticated = who !== false;
    await vi.waitFor(() =>
      http.expectOne('/api/auth/session').flush({
        authenticated,
        username: authenticated ? 'owner' : null,
        role: who === 'client' ? 'client' : authenticated ? 'admin' : null,
        owner: who === true,
      }),
    );
    await navigation;
    return harness;
  }

  it('sends a visitor to the login and remembers the page', async () => {
    await open('/catalog', false);
    expect(TestBed.inject(Router).url).toBe('/login?returnTo=%2Fcatalog');
  });

  it('asks for the sign-in when the address leads to a column', async () => {
    await open('/storage?drawer=2&column=3', false);
    expect(TestBed.inject(Router).url).toBe('/login?returnTo=%2Fstorage%3Fdrawer%3D2%26column%3D3');
  });

  it('shows everybody the shop at the bare address and at its earlier ones', async () => {
    const harness = await RouterTestingHarness.create();
    for (const [before, now] of [
      ['/', '/catalogo'],
      ['/explore', '/catalogo'],
      ['/explore/catalog?brand=Sabian&look=2', '/catalogo/platillos?brand=Sabian&look=2'],
      ['/explore/a1', '/catalogo/a1'],
    ]) {
      await harness.navigateByUrl(before);
      expect(TestBed.inject(Router).url).toBe(now);
    }
  });

  it('shows the shell with its navigation to the owner', async () => {
    const harness = await open('/catalog', true);
    const page = harness.routeNativeElement!;
    const links = [...page.querySelectorAll('nav a')].map((a) => a.textContent.trim());
    expect(links).toEqual([
      'Home',
      'Collection',
      'On their way',
      'Scan cymbals',
      'Dashboard',
      'Orders',
      'Offers',
      'Sales',
      'Gifts',
      'See the shop',
      'Acquisitions',
      'Valuation',
      'QR labels',
      'Sound library',
      'Backgrounds and logo',
      'Movements',
      'Gear Scout',
      'Models and brands',
      'Emails',
      'Admins',
      'My account',
    ]);
    expect(page.querySelector('nav a[aria-current="page"]')?.textContent.trim()).toBe(
      'Models and brands',
    );

    // Only the first three are in sight. The rest waits behind the three dots.
    const more = page.querySelector<HTMLElement>('.more')!;
    expect(more.querySelectorAll('a')).toHaveLength(links.length - 3);
    expect(more.classList).not.toContain('open');
    page.querySelector<HTMLElement>('.more-button')!.click();
    harness.detectChanges();
    expect(more.classList).toContain('open');
    page.querySelector<HTMLElement>('main')!.click();
    harness.detectChanges();
    expect(more.classList).not.toContain('open');
  });

  it('says how many cymbals are on their way, and asks again after a change', async () => {
    const harness = await open('/catalog', true);
    const page = harness.routeNativeElement!;
    const badge = () => page.querySelector('nav a[href="/deliveries"] .count')?.textContent;
    const answers = (count: number) =>
      vi.waitFor(() => {
        harness.detectChanges();
        const asked = http.match('/api/deliveries').filter((each) => !each.cancelled);
        expect(asked).toHaveLength(1);
        asked[0].flush(Array.from({ length: count }, () => ({})));
      });
    await answers(2);
    await vi.waitFor(() => {
      harness.detectChanges();
      expect(badge()).toBe('2');
    });

    const arrived = TestBed.inject(DeliveriesApi).arrived('a1', '2026-12-26');
    http.expectOne('/api/acquisitions/a1/delivery/arrival').flush(null);
    await arrived;
    harness.detectChanges();
    expect(badge()).toBe('2');
    await answers(0);
    await vi.waitFor(() => {
      harness.detectChanges();
      expect(badge()).toBeUndefined();
    });
  });

  it('says what waits behind the three dots, and forgets it with the page', async () => {
    const harness = await open('/catalog', true);
    const page = harness.routeNativeElement!;
    const offer = { state: 'PENDING', expiresAt: '2027-01-03T00:00:00Z' };
    const paid = { order: { payment: 'PAID', status: 'CONFIRMED', shipment: null, test: false } };
    await vi.waitFor(() => {
      harness.detectChanges();
      http.expectOne('/api/orders').flush({ mode: 'LIVE', emails: true, orders: [paid] });
      http
        .expectOne('/api/offers?open=true')
        .flush([
          { ...offer, state: 'COUNTERED', expiresAt: '2027-01-01T00:00:00Z' },
          offer,
          { ...offer, expiresAt: '2027-01-02T00:00:00Z' },
        ]);
      http.expectOne('/api/price-suggestions/waiting').flush([{ suggestion: { price: null } }]);
    });
    const count = (where: string) => page.querySelector(`${where} .count`)?.textContent;
    await vi.waitFor(() => {
      harness.detectChanges();
      expect(count('.more-button')).toBe('3');
    });
    expect(count('a[href="/orders"]')).toBe('1');
    expect(count('a[href="/offers"]')).toBe('2');
    const todo = TestBed.inject(Todo);
    expect(todo.answerBy()).toBe('2027-01-02T00:00:00Z');
    expect(todo.toApprove()).toBe(0);
    page.querySelector<HTMLElement>('.more-button')!.click();
    harness.detectChanges();
    expect(count('.more-button')).toBeUndefined();

    await harness.navigateByUrl('/catalogo');
    expect(todo.toAnswer()).toBe(0);
  });

  it('starts with the cases, also under their earlier address', async () => {
    const harness = await open('/?drawer=2&column=3', true);
    expect(TestBed.inject(Router).url).toBe('/storage?drawer=2&column=3');
    const page = harness.routeNativeElement!;
    expect(page.querySelector('h1')?.textContent).toBe('Your cases');
    expect(page.querySelector('nav a[aria-current="page"]')?.textContent.trim()).toBe('Home');
  });

  it('sends a client back to the shop instead of the private area', async () => {
    await open('/catalog', 'client');
    expect(TestBed.inject(Router).url).toBe('/catalogo');
  });

  it('shows the admins only to the owner', async () => {
    const harness = await open('/admins', 'admin');
    expect(TestBed.inject(Router).url).toBe('/storage');
    const links = [...harness.routeNativeElement!.querySelectorAll('nav a')].map((a) =>
      a.textContent.trim(),
    );
    expect(links).not.toContain('Admins');
    expect(links).toContain('My account');
  });

  it('returns to the login when the session has expired', async () => {
    await open('/catalog', true);
    http.expectOne('/api/manufacturers').flush(null, { status: 401, statusText: 'Unauthorized' });
    await vi.waitFor(() => expect(TestBed.inject(Router).url).toBe('/login?returnTo=%2Fcatalog'));
  });
});
