import { provideHttpClient, withXhr } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { CymbalModel } from '../collection/collection.api';
import { PastSalesPage } from './past-sales-page';
import { asInCatalog, readSales } from './past-sales.reader';

const TODAY = '2026-12-29';
const row = (...cells: string[]) => cells.join('\t');

describe('reading past sales', () => {
  const one = (text: string) => readSales(text, TODAY).sales[0];

  it('reads names, days and amounts, and takes zero for unknown', () => {
    const text = [
      row('Articulo', 'Buy date', 'Sell date', 'Buy price', 'Sell price'),
      row('Hi hats zbt 13 2', '2-Dec-22', '3/25/2023', '$0', '1111$'),
      row('Thin Crash B8 18', '15/02/2024', '20/03/2024', '$1,111', '2,222$'),
    ].join('\n');
    const { sales } = readSales(text, TODAY);
    expect(sales[0]).toMatchObject({
      brand: 'Zildjian',
      line: 'ZBT',
      model: 'Hi-Hat',
      type: 'HI_HAT',
      inches: 13,
      boughtOn: '2022-12-02',
      soldOn: '2023-03-25',
      paid: null,
      price: 1111,
      doubts: [],
    });
    expect(sales[1]).toMatchObject({
      brand: 'Sabian',
      line: 'B8',
      model: 'Thin Crash',
      soldOn: '2024-03-20',
      paid: 1111,
      price: 2222,
    });
  });

  it('follows the order of the headings', () => {
    const text = [
      row('Name', 'Sold for', 'Sold: date'),
      row('Planet Z Crash Ride 18', '900', '2024-05-06'),
    ].join('\n');
    expect(one(text)).toMatchObject({ line: 'Planet Z', price: 900, soldOn: '2024-05-06' });
  });

  it('reads rows that lost their empty cells in a chat', () => {
    const { sales, unsold } = readSales(
      'Ride zbt 20     25/03/2024    20/04/2024    $1,700    1800$\n' +
        'Ride Meinl HCS 20    1/4/2024        $1,100    1200$\n' +
        'Crash ZBT 14    none        0    $1,300',
      TODAY,
    );
    expect(sales).toHaveLength(1);
    expect(sales[0]).toMatchObject({ paid: 1700, price: 1800, soldOn: '2024-04-20' });
    expect(unsold).toEqual(['Ride Meinl HCS 20', 'Crash ZBT 14']);
  });

  it('decides an unclear day by the days around it, and says that it guessed', () => {
    const american = row('Ride zbt 20', '', '3/25/2023', '', '900');
    const mexican = row('Ride zbt 20', '', '25/03/2024', '', '900');
    const unclear = row('Ride zbt 20', '', '4/5/2024', '', '900');
    const { sales } = readSales(
      [american, unclear, '', mexican, mexican, unclear].join('\n'),
      TODAY,
    );
    expect(sales[1]).toMatchObject({ soldOn: '2024-04-05', doubts: ['DATE_GUESSED'] });
    expect(sales[4]).toMatchObject({ soldOn: '2024-05-04', doubts: ['DATE_GUESSED'] });
  });

  it('leaves out what cannot be true instead of correcting it', () => {
    expect(one(row('Ride zbt 20', '1/10/2207', '25/03/2024', '0', '900'))).toMatchObject({
      boughtOn: null,
      soldOn: '2024-03-25',
      doubts: ['DATE_IMPOSSIBLE'],
    });
    expect(one(row('Ride zbt 20', '26/03/2024', '25/03/2024', '0', '900'))).toMatchObject({
      boughtOn: null,
      doubts: ['SOLD_BEFORE_BOUGHT'],
    });
  });

  it('asks for a brand or line it does not know, and keeps stands and drums out', () => {
    const text = [
      row('Sabian 20 Ride', '', '25/03/2024', '', '900'),
      row('Atril hi hat Yamaha', '', '25/03/2024', '', '900'),
      row('Bateria Pearl', '', '25/03/2024', '', '900'),
    ].join('\n');
    const { sales, others } = readSales(text, TODAY);
    expect(sales).toHaveLength(1);
    expect(sales[0]).toMatchObject({ brand: 'Sabian', line: null, doubts: ['MODEL_GUESSED'] });
    expect(others).toEqual(['Atril hi hat Yamaha', 'Bateria Pearl']);
  });

  it('keeps equal rows apart, and finds the same ones again', () => {
    const line = row('Ride zbt 20', '', '25/03/2024', '', '900');
    const keys = () => readSales([line, line].join('\n'), TODAY).sales.map((each) => each.key);
    expect(new Set(keys()).size).toBe(2);
    expect(keys()).toEqual(keys());
  });

  it('uses the name of the catalog when only the spelling differs', () => {
    const model = {
      manufacturerName: 'Zildjian',
      productLine: 'ZBT',
      name: 'Hi-Hats',
      type: 'HI_HAT',
      diameterInches: 14,
    } as CymbalModel;
    const sale = one(row('Hi hats zbt 14', '', '25/03/2024', '', '900'));
    expect(asInCatalog(sale, [model]).model).toBe('Hi-Hats');
    expect(asInCatalog(sale, [{ ...model, diameterInches: 13 }]).model).toBe('Hi-Hat');
  });
});

describe('PastSalesPage', () => {
  it('saves a sale only when it is approved, and goes on with the next', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(withXhr()), provideHttpClientTesting(), provideRouter([])],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(PastSalesPage);
    const page: HTMLElement = fixture.nativeElement;
    fixture.detectChanges();
    http.expectOne('/api/past-sales').flush([]);
    http.expectOne('/api/cymbal-models').flush([]);
    await fixture.whenStable();

    const sold = ['', '25/03/2024', '0', '900'];
    page.querySelector('textarea')!.value = [
      row('Sabian 20 Ride', ...sold),
      row('Sabian 20 Ride', ...sold),
      row('Ride zbt 20', ...sold),
    ].join('\n');
    page.querySelector('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    expect(page.textContent).toContain('3 left to check');
    http.expectNone({ method: 'POST' });

    page.querySelector<HTMLInputElement>('#line')!.value = 'AA';
    page.querySelector('form')!.dispatchEvent(new Event('submit'));
    const saved = http.expectOne({ method: 'POST', url: '/api/past-sales' });
    expect(saved.request.body).toMatchObject({
      manufacturer: 'Sabian',
      productLine: 'AA',
      market: 'MEXICO',
      soldOn: '2024-03-25',
      price: 900,
      paid: null,
      grade: null,
    });
    saved.flush({ id: 'p1' });
    await vi.waitFor(async () => {
      TestBed.tick();
      http.expectOne('/api/past-sales').flush([]);
    });
    await fixture.whenStable();
    expect(page.textContent).toContain('2 left to check');
    // The same name gets the same line.
    expect(page.querySelector<HTMLInputElement>('#line')!.value).toBe('AA');

    [...page.querySelectorAll('button')]
      .find((button) => button.textContent.includes('Leave it out'))!
      .click();
    await fixture.whenStable();
    expect(page.querySelector('h2')!.textContent).toBe('Ride zbt 20');
    http.expectNone({ method: 'POST' });
  });
});
