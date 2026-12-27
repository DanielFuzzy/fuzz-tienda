import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Claim, OwnedGift } from './gifts.api';
import { GiftsPage } from './gifts-page';

const GIFT: OwnedGift = {
  id: 'g1',
  details: {
    name: 'Plumilla',
    description: null,
    note: 'From the fair',
    figure: 'PICK',
    totalQuantity: 10,
    startsAt: '2026-12-01T00:00:00Z',
    endsAt: '2099-01-01T00:00:00Z',
    holdHours: 48,
    placement: { displayCase: 2, column: 5, x: 0.5, size: 1, angle: 0 },
  },
  hasPicture: false,
  stage: 'ACTIVE',
  available: 7,
  reserved: 2,
  delivered: 1,
  version: 3,
};
const claim = (id: string, stage: Claim['stage']): Claim => ({
  id,
  giftId: 'g1',
  giftName: 'Plumilla',
  code: `FUZZ-${id}`,
  stage,
  foundAt: '2026-12-20T12:00:00Z',
  heldUntil: '2026-12-22T12:00:00Z',
});

describe('GiftsPage', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<GiftsPage>;
  let page: HTMLElement;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(GiftsPage);
    page = fixture.nativeElement;
    fixture.detectChanges();
  });

  async function answer(gifts: OwnedGift[], claims: Claim[] = []): Promise<void> {
    (await vi.waitFor(() => http.expectOne('/api/gifts'))).flush(gifts);
    http.expectOne('/api/gifts/claims?code=').flush(claims);
    await fixture.whenStable();
  }

  const button = (label: string) =>
    [...page.querySelectorAll('button')].find((each) => each.textContent!.trim() === label)!;

  it('counts what is left, and pauses', async () => {
    await answer([GIFT]);
    expect(page.textContent).toContain('7 left of 10 · 2 reserved · 1 handed over');
    expect(page.querySelector('.stage')!.textContent).toBe('Can be found now');
    button('Pause').click();
    const sent = http.expectOne('/api/gifts/g1/pause');
    expect(sent.request.body).toEqual({ version: 3 });
    sent.flush(null);
    await answer([{ ...GIFT, stage: 'PAUSED' }]);
    expect(button('Continue')).toBeDefined();
  });

  it('offers for each find only what is possible', async () => {
    const all = (['HELD', 'EXPIRED', 'CONFIRMED', 'DELIVERED', 'RELEASED'] as const).map((stage) =>
      claim(stage, stage),
    );
    await answer([GIFT], all);
    const steps = [...page.querySelectorAll('.claims li')].map((row) =>
      [...row.querySelectorAll('button')].map((each) => each.textContent!.trim()),
    );
    expect(steps).toEqual([
      ['They buy: confirm', 'Give it back'],
      ['They buy: confirm'],
      ['Handed over', 'Give it back'],
      [],
      [],
    ]);
    button('They buy: confirm').click();
    http.expectOne('/api/gifts/claims/HELD/confirmation').flush(null);
    await answer([GIFT], all);
  });

  it('places a new gift where visitors see it, without asking for the real storage', async () => {
    await answer([]);
    button('New gift').click();
    fixture.detectChanges();
    http.expectOne('/api/showroom/cymbals').flush([]);
    await fixture.whenStable();
    const write = (id: string, value: string, event = 'input') => {
      const field = page.querySelector<HTMLInputElement>(`#${id}`)!;
      field.value = value;
      field.dispatchEvent(new Event(event));
    };
    write('gift-name', 'Baquetas');
    write('gift-quantity', '5');
    write('gift-figure', 'STICKS', 'change');
    write('gift-case', '2', 'change');
    write('gift-column', '7', 'change');
    write('gift-start', '2027-01-05T09:30', 'change');
    write('gift-end', '2027-02-05T09:30', 'change');
    await fixture.whenStable();
    expect(page.querySelector('[data-gift] image')!.getAttribute('href')).toBe('/gifts/sticks.svg');
    page.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true }));
    const sent = http.expectOne({ method: 'POST', url: '/api/gifts' });
    expect(sent.request.body).toMatchObject({
      name: 'Baquetas',
      totalQuantity: 5,
      figure: 'STICKS',
      startsAt: new Date(2027, 0, 5, 9, 30).toISOString(),
      placement: { displayCase: 2, column: 7 },
    });
    sent.flush({ id: 'g2' });
    await answer([GIFT]);
    expect(page.querySelector('form')).toBeNull();
  });

  it('wants a picture before saving a gift with an own one', async () => {
    await answer([]);
    button('New gift').click();
    fixture.detectChanges();
    http.expectOne('/api/showroom/cymbals').flush([]);
    await fixture.whenStable();
    const figure = page.querySelector<HTMLSelectElement>('#gift-figure')!;
    figure.value = 'OWN';
    figure.dispatchEvent(new Event('change'));
    page.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true }));
    await fixture.whenStable();
    expect(page.querySelector('[role=alert]')!.textContent).toContain('Choose a picture');
  });

  it('goes on where saving has stopped, instead of making a second gift', async () => {
    URL.createObjectURL = () => 'blob:preview';
    URL.revokeObjectURL = () => undefined;
    await answer([]);
    button('New gift').click();
    fixture.detectChanges();
    http.expectOne('/api/showroom/cymbals').flush([]);
    await fixture.whenStable();
    const figure = page.querySelector<HTMLSelectElement>('#gift-figure')!;
    figure.value = 'OWN';
    figure.dispatchEvent(new Event('change'));
    await fixture.whenStable();
    const input = page.querySelector<HTMLInputElement>('input[type=file]')!;
    const file = new File(['x'], 'pick.png', { type: 'image/png' });
    Object.defineProperty(input, 'files', { value: [file] });
    input.dispatchEvent(new Event('change'));
    const save = () =>
      page.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true }));
    const upload = () => vi.waitFor(() => http.expectOne('/api/gifts/g9/picture'));

    save();
    http.expectOne({ method: 'POST', url: '/api/gifts' }).flush({ id: 'g9' });
    (await upload()).flush({ detail: 'No' }, { status: 422, statusText: 'Unprocessable' });
    await vi.waitFor(async () => {
      await fixture.whenStable();
      expect(page.querySelector('[role=alert]')).not.toBeNull();
    });
    save();
    (await upload()).flush(null);
    const edit = await vi.waitFor(() => http.expectOne({ method: 'PUT', url: '/api/gifts/g9' }));
    expect(edit.request.body.version).toBe(1);
    edit.flush(null);
    await answer([GIFT]);
  });
});
