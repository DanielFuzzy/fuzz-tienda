import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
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

  it('shows the shell with its navigation to the owner', async () => {
    const harness = await open('/catalog', true);
    const page = harness.routeNativeElement!;
    const links = [...page.querySelectorAll('nav a')].map((a) => a.textContent.trim());
    expect(links).toEqual([
      'Dashboard',
      'Collection',
      'Add cymbal',
      'Storage',
      'On their way',
      'Movements',
      'Acquisitions',
      'Valuation',
      'QR labels',
      'Sales',
      'Public collection',
      'Catalog',
    ]);
    expect(page.querySelector('nav a[aria-current="page"]')?.textContent.trim()).toBe('Catalog');
  });

  it('returns to the login when the session has expired', async () => {
    await open('/catalog', true);
    http.expectOne('/api/manufacturers').flush(null, { status: 401, statusText: 'Unauthorized' });
    await vi.waitFor(() => expect(TestBed.inject(Router).url).toBe('/login?returnTo=%2Fcatalog'));
  });
});
