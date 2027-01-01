import { Location } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { useLanguage } from '../../shared/i18n/i18n';
import { CollectionPage } from './collection-page';

describe('CollectionPage', () => {
  const maker = '11111111-2222-3333-4444-555555555555';
  let http: HttpTestingController;
  let harness: RouterTestingHarness;
  let page: HTMLElement;
  const url = () => TestBed.inject(Router).url;
  const field = (id: string) => page.querySelector<HTMLInputElement>(`#${id}`)!;

  beforeEach(() => {
    void useLanguage('en');
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: 'collection', component: CollectionPage }]),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  /** Answers the search that the page has sent, and says what it asked for. */
  async function asked(
    answer: object = { items: [], total: 60, page: 0, size: 24 },
    last = true,
  ): Promise<Record<string, string>> {
    let sent: Record<string, string> = {};
    await vi.waitFor(() => {
      harness.fixture.detectChanges();
      const search = http.expectOne((each) => each.url === '/api/cymbals');
      const { params } = search.request;
      sent = Object.fromEntries(params.keys().map((key) => [key, params.get(key)!]));
      search.flush(answer);
    });
    // It isn't stable while it still asks for more.
    if (last) {
      await harness.fixture.whenStable();
    }
    return sent;
  }

  async function open(query = '', answer?: object, last = true): Promise<Record<string, string>> {
    harness = await RouterTestingHarness.create(`/collection${query}`);
    page = harness.routeNativeElement!;
    http.expectOne('/api/manufacturers').flush([{ id: maker, name: 'Paiste' }]);
    http.expectOne('/api/selling-overview').flush([
      { cymbalId: 'a', availability: 'AVAILABLE_FOR_PURCHASE', price: null },
      { cymbalId: 'b', availability: 'IN_COLLECTION_NOT_FOR_SALE', price: null },
    ]);
    http.expectOne('/api/storage/drawers').flush({
      drawers: [{ number: 1, compartments: [{ number: 2, cymbals: [{ id: 'b' }] }] }],
    });
    http.expectOne('/api/storage/units').flush([]);
    return asked(answer, last);
  }

  it('writes what is searched into the address', async () => {
    await open();
    expect(url()).toBe('/collection');
    field('q').value = 'Paiste';
    field('q').dispatchEvent(new Event('input'));
    expect(await asked()).toMatchObject({ q: 'Paiste', page: '0' });
    expect(url()).toBe('/collection?q=Paiste');
  });

  it('comes back with the filters and the page of the address', async () => {
    const sent = await open(
      `?q=Paiste&manufacturerId=${maker}&type=RIDE&maxDiameter=20&sort=NAME&page=3`,
    );
    expect(sent).toEqual({
      q: 'Paiste',
      manufacturerId: maker,
      type: 'RIDE',
      maxDiameter: '20',
      status: 'IN_COLLECTION',
      sort: 'NAME',
      page: '2',
      size: '24',
    });
    expect(field('q').value).toBe('Paiste');
    expect(field('manufacturer').value).toBe(maker);
    expect(field('type').value).toBe('RIDE');
    expect(page.querySelector('.toggle')!.getAttribute('aria-expanded')).toBe('true');
  });

  it('follows the back button and the link in the menu', async () => {
    await open('?q=Paiste');
    TestBed.inject(Router).setUpLocationChangeListener();
    await TestBed.inject(Router).navigateByUrl('/collection');
    expect(await asked()).not.toHaveProperty('q');
    expect(field('q').value).toBe('');
    TestBed.inject(Location).back();
    expect(await asked()).toMatchObject({ q: 'Paiste' });
    expect(field('q').value).toBe('Paiste');
  });

  it('looks through all pages for what the collection itself does not know', async () => {
    const item = (id: string) => ({ id, type: 'RIDE', diameterInches: 20, modelName: id });
    const sent = await open(
      '?sale=AVAILABLE_FOR_PURCHASE&type=RIDE',
      {
        items: [item('b')],
        total: 2,
      },
      false,
    );
    expect(sent).toMatchObject({ type: 'RIDE', page: '0', size: '100' });
    expect(sent).not.toHaveProperty('sale');
    expect(await asked({ items: [item('a')], total: 2 }, false)).toMatchObject({ page: '1' });
    const found = () =>
      [...page.querySelectorAll('.name a')].map((each) => each.getAttribute('href'));
    await vi.waitFor(() => {
      harness.fixture.detectChanges();
      http.match((each) => each.url.startsWith('/api/media')).forEach((each) => each.flush([]));
      expect(found()).toEqual(['/cymbals/a']);
    });
    // Another place needs no other question to the server.
    field('place').value = 'CASES';
    field('place').dispatchEvent(new Event('change'));
    await vi.waitFor(() => {
      harness.fixture.detectChanges();
      expect(page.textContent).toContain('No cymbals match these filters.');
    });
    http.expectNone((each) => each.url === '/api/cymbals');
  });

  it('leaves out what makes no sense', async () => {
    const sent = await open(
      '?manufacturerId=nope&type=toString&grade=X&minDiameter=-1&maxDiameter=big&status=GONE&page=-4',
    );
    expect(sent).toEqual({ status: 'IN_COLLECTION', sort: 'NEWEST', page: '0', size: '24' });
  });
});
