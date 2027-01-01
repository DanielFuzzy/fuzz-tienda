import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { useLanguage } from '../../shared/i18n/i18n';
import { CymbalSummary } from './collection.api';
import { CymbalTable } from './cymbal-table';
import { Selling, placesOf } from './selling';

const cymbal = (id: string): CymbalSummary => ({
  id,
  manufacturerName: 'Paiste',
  productLine: '2002',
  modelName: `Ride ${id}`,
  type: 'RIDE',
  diameterInches: 20,
  nickname: null,
  serialNumber: null,
  currentGrade: null,
  status: 'IN_COLLECTION',
  registeredAt: '2026-12-01T00:00:00Z',
});

describe('CymbalTable', () => {
  let fixture: ComponentFixture<CymbalTable>;
  let page: HTMLElement;

  beforeEach(async () => {
    void useLanguage('en');
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    fixture = TestBed.createComponent(CymbalTable);
    page = fixture.nativeElement;
    const selling: Selling[] = [
      {
        cymbalId: 'a',
        availability: 'AVAILABLE_FOR_PURCHASE',
        price: { amount: 2500, currency: 'MXN' },
      },
      { cymbalId: 'b', availability: 'IN_COLLECTION_NOT_FOR_SALE', price: null },
    ];
    fixture.componentRef.setInput('cymbals', [cymbal('a'), cymbal('b')]);
    fixture.componentRef.setInput('selling', new Map(selling.map((each) => [each.cymbalId, each])));
    fixture.componentRef.setInput('places', new Map([['a', { kind: 'CASES', name: 'Drawer 1' }]]));
    fixture.componentRef.setInput('chosen', new Set());
    fixture.detectChanges();
    TestBed.inject(HttpTestingController).expectOne('/api/media/covers?cymbalIds=a,b').flush([]);
    await fixture.whenStable();
  });

  const rows = () =>
    [...page.querySelectorAll('tbody tr')].map((row) =>
      [...row.querySelectorAll('td')].slice(3).map((each) => each.textContent.trim()),
    );

  it('says what each costs, whether it is for sale, and where it is', () => {
    expect(rows()).toEqual([
      ['Not assessed', 'MX$2,500.00', 'For sale', 'Drawer 1'],
      ['Not assessed', 'No price', 'Not for sale', 'No place'],
    ]);
  });

  it('claims nothing about the place before it is known', () => {
    fixture.componentRef.setInput('places', null);
    fixture.detectChanges();
    expect(rows().map((each) => each[3])).toEqual(['', '']);
  });

  it('chooses one, or all of a page beside those of another', () => {
    fixture.componentRef.setInput('chosen', new Set(['z']));
    fixture.detectChanges();
    const boxes = [...page.querySelectorAll<HTMLInputElement>('input')];
    const press = (at: number) => {
      boxes[at].click();
      fixture.detectChanges();
      return [...fixture.componentInstance.chosen()].sort();
    };
    expect(press(1)).toEqual(['a', 'z']);
    expect(boxes[0].checked).toBe(false);
    expect(press(0)).toEqual(['a', 'b', 'z']);
    expect(press(0)).toEqual(['z']);
  });

  it('knows the place in the cases and in other storage', () => {
    const places = placesOf(
      {
        drawers: [{ number: 2, compartments: [{ number: 3, cymbals: [{ id: 'a' }] }] }],
      } as unknown as Parameters<typeof placesOf>[0],
      [
        { name: 'Bag', stacks: [{ name: 'Front', cymbals: [{ id: 'b' }] }] },
      ] as unknown as Parameters<typeof placesOf>[1],
    );
    expect([...places]).toEqual([
      ['b', { kind: 'OTHER', name: 'Bag · Front' }],
      ['a', { kind: 'CASES', name: 'Drawer 2, C3' }],
    ]);
  });
});
