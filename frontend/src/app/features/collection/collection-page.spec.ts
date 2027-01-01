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
  async function asked(): Promise<Record<string, string>> {
    let sent: Record<string, string> = {};
    await vi.waitFor(() => {
      harness.fixture.detectChanges();
      const search = http.expectOne((each) => each.url === '/api/cymbals');
      const { params } = search.request;
      sent = Object.fromEntries(params.keys().map((key) => [key, params.get(key)!]));
      search.flush({ items: [], total: 60, page: 0, size: 24 });
    });
    await harness.fixture.whenStable();
    return sent;
  }

  async function open(query = ''): Promise<Record<string, string>> {
    harness = await RouterTestingHarness.create(`/collection${query}`);
    page = harness.routeNativeElement!;
    http.expectOne('/api/manufacturers').flush([{ id: maker, name: 'Paiste' }]);
    return asked();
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

  it('leaves out what makes no sense', async () => {
    const sent = await open(
      '?manufacturerId=nope&type=toString&grade=X&minDiameter=-1&maxDiameter=big&status=GONE&page=-4',
    );
    expect(sent).toEqual({ status: 'IN_COLLECTION', sort: 'NEWEST', page: '0', size: '24' });
  });
});
