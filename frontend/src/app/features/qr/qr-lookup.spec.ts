import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { QrLookup } from './qr-lookup';

const TAG = 'FT-0123456789ABCDEF';
const LABEL = {
  id: 'l1',
  origin: 'PREPRINTED',
  status: 'AVAILABLE',
  publicCode: null,
  payload: TAG,
  cymbal: null,
  registeredAt: '2026-01-01T00:00:00Z',
};
const CYMBAL = {
  id: 'c1',
  manufacturerName: 'Paiste',
  productLine: '2002',
  modelName: 'Crash',
  diameterInches: 18,
  nickname: null,
};

describe('QrLookup', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<QrLookup>;
  let page: HTMLElement;
  let navigate: ReturnType<typeof vi.spyOn>;

  const button = (label: string) =>
    [...page.querySelectorAll('button')].find((each) => each.textContent.trim() === label);

  async function click(label: string): Promise<void> {
    button(label)!.click();
    await fixture.whenStable();
  }

  async function shows(text: string): Promise<void> {
    await vi.waitFor(() => expect(page.textContent).toContain(text));
    await fixture.whenStable();
  }

  /** Scans the tag; null stands for a code that the vault doesn't know. */
  async function scan(label: object | null): Promise<void> {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    fixture = TestBed.createComponent(QrLookup);
    page = fixture.nativeElement;
    await fixture.whenStable();
    page.querySelector<HTMLInputElement>('#typed-code')!.value = TAG;
    await click('Use this content');
    const asked = http.expectOne('/api/qr-labels/resolve');
    expect(asked.request.body).toEqual({ payload: TAG });
    if (label) {
      asked.flush(label);
    } else {
      asked.flush({ code: 'unknown_code' }, { status: 404, statusText: 'Not Found' });
    }
  }

  async function choosePaiste(): Promise<void> {
    // The page only settles once the search is answered.
    button('Choose the cymbal')!.click();
    await vi.waitFor(() =>
      http.expectOne((each) => each.url === '/api/cymbals').flush({ items: [CYMBAL], total: 1 }),
    );
    await shows('Paiste 2002 Crash 18″');
    await click('Paiste 2002 Crash 18″');
  }

  it('opens the cymbal of an assigned label at once', async () => {
    await scan({ ...LABEL, status: 'ASSIGNED', cymbal: { id: 'c7' } });
    await vi.waitFor(() => expect(navigate).toHaveBeenCalledWith(['/cymbals', 'c7']));
  });

  it('links an unknown code to the chosen cymbal, but only when confirmed', async () => {
    await scan(null);
    await shows('New code');
    expect(page.textContent).toContain(TAG);
    await choosePaiste();
    http.expectNone('/api/cymbals/c1/qr-label/scanned');

    await click('Link and open it');
    const link = http.expectOne('/api/cymbals/c1/qr-label/scanned');
    expect(link.request.body).toEqual({ payload: TAG, previousLabel: null });
    link.flush({ ...LABEL, status: 'ASSIGNED' });
    await vi.waitFor(() => expect(navigate).toHaveBeenCalledWith(['/cymbals', 'c1']));
  });

  it('asks what happened to the label that the chosen cymbal already has', async () => {
    await scan(LABEL);
    await shows('This label is free.');
    expect(button('Register as available')).toBeUndefined();
    await choosePaiste();
    await click('Link and open it');
    http
      .expectOne('/api/cymbals/c1/qr-label/scanned')
      .flush({ code: 'cymbal_has_label' }, { status: 409, statusText: 'Conflict' });
    await shows('What happened to that one?');
    expect(navigate).not.toHaveBeenCalled();

    const fate = page.querySelector<HTMLSelectElement>('#lookup-fate')!;
    fate.value = 'LOST';
    fate.dispatchEvent(new Event('change'));
    await click('Link and open it');
    expect(http.expectOne('/api/cymbals/c1/qr-label/scanned').request.body).toEqual({
      payload: TAG,
      previousLabel: 'LOST',
    });
  });

  it('offers a lost label only after it was found', async () => {
    await scan({ ...LABEL, status: 'LOST' });
    await shows('You marked this label as lost.');
    expect(button('Choose the cymbal')).toBeUndefined();
    await click('Found it');
    http.expectOne('/api/qr-labels/l1/found').flush(null);
    await vi.waitFor(() => expect(button('Choose the cymbal')).toBeDefined());
  });

  it('offers nothing for a retired label', async () => {
    await scan({ ...LABEL, status: 'RETIRED' });
    await shows('This label is retired');
    expect(button('Choose the cymbal')).toBeUndefined();
    expect(button('Scan another label')).toBeDefined();
  });
});
