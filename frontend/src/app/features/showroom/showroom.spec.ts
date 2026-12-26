import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { ExhibitPage } from './exhibit-page';
import { Exhibit, search } from './showroom.api';
import { ShowroomPage } from './showroom-page';

const exhibit = (id: string, more: Partial<Exhibit> = {}): Exhibit => ({
  id,
  manufacturer: 'Zildjian',
  productLine: 'K',
  model: `Crash ${id}`,
  type: 'CRASH',
  diameterInches: 18,
  grade: 'GOOD',
  availability: 'IN_COLLECTION_NOT_FOR_SALE',
  price: null,
  onItsWay: false,
  expectedBy: null,
  cutOut: false,
  photo: null,
  ...more,
});

const COLLECTION = [
  exhibit('a', { cutOut: true }),
  exhibit('b', { diameterInches: 14, photo: 'p1' }),
  exhibit('c', {
    manufacturer: 'Sabian',
    productLine: 'HHX',
    diameterInches: 20,
    availability: 'AVAILABLE_FOR_PURCHASE',
    price: { amount: 250, currency: 'USD' },
  }),
];
const NOTHING = { text: '', brand: '', type: '', inches: '', grade: '', availability: '' };

let http: HttpTestingController;

beforeEach(() => {
  TestBed.configureTestingModule({
    providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
  });
  http = TestBed.inject(HttpTestingController);
});

describe('searching the public collection', () => {
  const ids = (change: Partial<typeof NOTHING>) =>
    search(COLLECTION, { ...NOTHING, ...change }, 'SMALLEST').map((each) => each.id);

  it('finds by words, size, brand and availability', () => {
    expect(ids({})).toEqual(['b', 'a', 'c']);
    expect(ids({ text: 'zildjian 18"' })).toEqual(['a']);
    expect(ids({ text: 'SABIÁN' })).toEqual(['c']);
    expect(ids({ inches: '14' })).toEqual(['b']);
    expect(ids({ availability: 'AVAILABLE_FOR_PURCHASE' })).toEqual(['c']);
    expect(ids({ brand: 'Sabian', inches: '14' })).toEqual([]);
  });
});

describe('ShowroomPage', () => {
  let fixture: ComponentFixture<ShowroomPage>;
  let page: HTMLElement;

  async function open(answer: Exhibit[], view?: string): Promise<void> {
    fixture = TestBed.createComponent(ShowroomPage);
    fixture.componentRef.setInput('view', view);
    page = fixture.nativeElement;
    fixture.detectChanges();
    http.expectOne('/api/showroom/cymbals').flush(answer);
    await fixture.whenStable();
  }

  const press = async (label: string) => {
    [...page.querySelectorAll('button')].find((each) => each.textContent.includes(label))!.click();
    await fixture.whenStable();
  };

  it('lets visitors look through one brand after the other', async () => {
    await open(COLLECTION);
    const shown = () =>
      [...page.querySelectorAll('cv-cymbal-row .cymbal')].map((each) =>
        each.getAttribute('data-cymbal'),
      );
    expect(shown()).toEqual(['c']);
    expect(page.querySelector('.quick')!.textContent).toContain('$250.00');
    await press('Zildjian');
    expect(shown()).toEqual(['b', 'a']);
    expect(page.querySelector('.quick')!.textContent).toContain('Not for sale');
    expect(
      [...page.querySelectorAll('cv-cymbal-row img')].map((each) => each.getAttribute('src')),
    ).toEqual(['/api/showroom/cymbals/b/photos/p1/small', '/api/showroom/cymbals/a/front']);

    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    const second = page.querySelectorAll<HTMLElement>('cv-cymbal-row .cymbal')[1];
    second.click();
    await fixture.whenStable();
    expect(navigate).not.toHaveBeenCalled();
    second.click();
    expect(navigate).toHaveBeenCalledWith(['/explore', 'a']);
  });

  it('lists everything, page by page', async () => {
    await open(
      Array.from({ length: 30 }, (_, i) => exhibit(`${i}`)),
      'list',
    );
    expect(page.querySelectorAll('.cards li')).toHaveLength(24);
    await press('Next');
    expect(page.querySelectorAll('.cards li')).toHaveLength(6);
  });

  it('offers a way back when nothing is found', async () => {
    await open(COLLECTION, 'list');
    const text = page.querySelector<HTMLInputElement>('#wish-text')!;
    text.value = 'gong';
    text.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    expect(page.textContent).toContain('No cymbal fits.');
    await press('Clear the search');
    expect(page.querySelectorAll('.cards li')).toHaveLength(3);
  });

  it('is honest when there is nothing on show', async () => {
    await open([]);
    expect(page.textContent).toContain('There is nothing on show yet.');
  });
});

describe('ExhibitPage', () => {
  async function open(one: Exhibit, more: object = {}): Promise<HTMLElement> {
    const fixture = TestBed.createComponent(ExhibitPage);
    fixture.componentRef.setInput('id', one.id);
    fixture.detectChanges();
    http.expectOne(`/api/showroom/cymbals/${one.id}`).flush({
      exhibit: one,
      alloy: null,
      weightGrams: null,
      productionYear: null,
      finish: null,
      backCutOut: false,
      photos: [],
      description: null,
      offerUrl: null,
      ...more,
    });
    await fixture.whenStable();
    return fixture.nativeElement;
  }

  it('leads to the offer only when the cymbal is for sale there', async () => {
    const offerUrl = 'https://www.facebook.com/marketplace/item/1';
    const offered = await open(COLLECTION[2], { offerUrl });
    expect(offered.querySelector('a[target=_blank]')!.getAttribute('href')).toBe(offerUrl);
    const kept = await open(COLLECTION[0]);
    expect(kept.querySelector('a[target=_blank]')).toBeNull();
    expect(kept.textContent).toContain('Not for sale');
  });

  it('shows only sides that were photographed', async () => {
    const page = await open(COLLECTION[0], { photos: ['p1'] });
    expect(
      [...page.querySelectorAll('ul button')].map((each) => each.getAttribute('aria-label')),
    ).toEqual(['Front', 'Photo 1']);
  });
});
