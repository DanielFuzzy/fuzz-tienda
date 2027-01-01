import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { CUSTOM_ELEMENTS_SCHEMA } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { RouterLink, provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { LocalDatePipe, LocalNumberPipe, TranslatePipe, useLanguage } from '../../shared/i18n/i18n';
import { CymbalPage } from './cymbal-page';

const CYMBAL = {
  id: 'a',
  model: {
    manufacturerName: 'Paiste',
    productLine: '2002',
    name: 'Ride',
    type: 'RIDE',
    diameterInches: 20,
  },
  status: 'IN_COLLECTION',
  weightSource: 'ESTIMATED',
  registeredAt: '2026-12-01T00:00:00Z',
};

describe('CymbalPage', () => {
  let harness: RouterTestingHarness;
  let page: HTMLElement;

  beforeEach(() => {
    void useLanguage('en');
    TestBed.configureTestingModule({
      providers: [
        provideRouter(
          [{ path: 'cymbals/:id', component: CymbalPage }],
          withComponentInputBinding(),
        ),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });
    // What the sections hold has tests of its own.
    TestBed.overrideComponent(CymbalPage, {
      set: {
        imports: [RouterLink, LocalDatePipe, LocalNumberPipe, TranslatePipe],
        schemas: [CUSTOM_ELEMENTS_SCHEMA],
      },
    });
  });

  async function open(address: string, price: object | null = null): Promise<void> {
    const answers: Record<string, unknown> = {
      '/api/cymbals/a': CYMBAL,
      '/api/selling-overview': [
        { cymbalId: 'a', availability: 'IN_COLLECTION_NOT_FOR_SALE', price },
      ],
    };
    harness = await RouterTestingHarness.create();
    const opened = harness.navigateByUrl(address);
    const http = TestBed.inject(HttpTestingController);
    for (let round = 0; round < 5; round++) {
      await new Promise((done) => setTimeout(done));
      harness.fixture.detectChanges();
      http.match(() => true).forEach((each) => each.flush(answers[each.request.url] ?? []));
    }
    await opened;
    await harness.fixture.whenStable();
    page = harness.routeNativeElement!.parentElement!;
  }

  const chosen = () => page.querySelector('.sections [aria-current]')?.textContent.trim();
  const inSight = () => page.querySelectorAll('.section:not([hidden])').length;
  const missing = () => [...page.querySelectorAll('.missing a')].map((a) => a.textContent.trim());

  it('begins with the summary and shows one section at a time', async () => {
    await open('/cymbals/a');
    expect([chosen(), inSight()]).toEqual(['Summary', 1]);
  });

  it('has an address for each section', async () => {
    await open('/cymbals/a?section=money');
    expect([chosen(), inSight()]).toEqual(['Money', 1]);
  });

  it('opens the section that holds what another page links to', async () => {
    Element.prototype.scrollIntoView ??= () => undefined;
    vi.stubGlobal(
      'ResizeObserver',
      class {
        observe = () => undefined;
        disconnect = () => undefined;
      },
    );
    await open('/cymbals/a#sounds');
    expect(chosen()).toBe('Photos and sound');
    vi.unstubAllGlobals();
  });

  it('takes an unknown section for the summary', async () => {
    await open('/cymbals/a?section=toString');
    expect(chosen()).toBe('Summary');
  });

  it('says what a buyer would still ask for', async () => {
    await open('/cymbals/a');
    expect(missing()).toEqual(['The condition', 'A measured weight', 'A price']);
  });

  it('misses no price once there is one', async () => {
    await open('/cymbals/a', { amount: 2000, currency: 'MXN' });
    expect(missing()).not.toContain('A price');
    expect(page.querySelector('dl')?.textContent).toContain('MX$2,000.00');
  });
});
