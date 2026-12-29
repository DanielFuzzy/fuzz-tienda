import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { DeliveriesApi } from './features/deliveries/deliveries.api';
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

  async function open(url: string, authenticated: boolean): Promise<RouterTestingHarness> {
    const harness = await RouterTestingHarness.create();
    const navigation = harness.navigateByUrl(url);
    await vi.waitFor(() =>
      http
        .expectOne('/api/auth/session')
        .flush({ authenticated, username: authenticated ? 'owner' : null }),
    );
    await navigation;
    return harness;
  }

  it('sends a visitor to the login and remembers the page', async () => {
    await open('/catalog', false);
    expect(TestBed.inject(Router).url).toBe('/login?returnTo=%2Fcatalog');
  });

  it('shows the shop to a visitor who comes without a page', async () => {
    await open('/', false);
    expect(TestBed.inject(Router).url).toBe('/catalogo');
  });

  it('asks for the sign-in when the address leads to a column', async () => {
    await open('/?drawer=2&column=3', false);
    expect(TestBed.inject(Router).url).toBe('/login?returnTo=%2F%3Fdrawer%3D2%26column%3D3');
  });

  it('still knows the earlier addresses of the shop', async () => {
    const harness = await RouterTestingHarness.create();
    for (const [before, now] of [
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
      'Dashboard',
      'Movements',
      'Acquisitions',
      'Valuation',
      'QR labels',
      'Sales',
      'Gifts',
      'Public collection',
      'Catalog',
    ]);
    expect(page.querySelector('nav a[aria-current="page"]')?.textContent.trim()).toBe('Catalog');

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

  it('starts with the cases, also under their earlier address', async () => {
    const harness = await open('/storage?drawer=2&column=3', true);
    expect(TestBed.inject(Router).url).toBe('/?drawer=2&column=3');
    const page = harness.routeNativeElement!;
    expect(page.querySelector('h1')?.textContent).toBe('Your cases');
    expect(page.querySelector('nav a[aria-current="page"]')?.textContent.trim()).toBe('Home');
  });

  it('returns to the login when the session has expired', async () => {
    await open('/catalog', true);
    http.expectOne('/api/manufacturers').flush(null, { status: 401, statusText: 'Unauthorized' });
    await vi.waitFor(() => expect(TestBed.inject(Router).url).toBe('/login?returnTo=%2Fcatalog'));
  });
});
