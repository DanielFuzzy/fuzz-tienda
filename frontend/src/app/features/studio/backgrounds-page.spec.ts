import { provideHttpClient, withXhr } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { BackgroundsPage } from './backgrounds-page';
import { Background, BackgroundSettings } from './studio.api';

const LIST = '/api/studio/backgrounds';

const background = (change: Partial<BackgroundSettings> = {}): Background => ({
  id: 'b1',
  picture: 'p',
  createdAt: '2026-12-26T10:00:00Z',
  settings: {
    name: 'Stage',
    profiles: ['SINGLE_CYMBAL'],
    views: ['FRONT'],
    placement: { x: 0.5, y: 0.45, size: 0.8 },
    referenceInches: null,
    light: 'LEFT',
    variation: { across: 0.01, down: 0.01, scale: 0.01, framing: 0.04, rotation: 0 },
    enabled: false,
    ...change,
  },
});

describe('BackgroundsPage', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<BackgroundsPage>;
  let page: HTMLElement;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(withXhr()), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(BackgroundsPage);
    page = fixture.nativeElement;
    fixture.detectChanges();
    http.expectOne('/api/studio/logo').flush({ picture: null });
  });

  async function answer(list: Background[]): Promise<void> {
    (await vi.waitFor(() => http.expectOne({ method: 'GET', url: LIST }))).flush(list);
    await fixture.whenStable();
  }

  const button = (label: string) =>
    [...page.querySelectorAll('button')].find((each) => each.textContent?.trim() === label)!;

  function type(selector: string, value: string): void {
    const input = page.querySelector<HTMLInputElement>(selector)!;
    input.value = value;
    input.dispatchEvent(new Event('input'));
  }

  it('adds a photo under its name and shows why it was refused', async () => {
    await answer([]);
    const input = page.querySelector<HTMLInputElement>('input[type=file]')!;
    const file = new File(['x'], 'my studio.jpg', { type: 'image/jpeg' });
    Object.defineProperty(input, 'files', { value: [file] });
    input.dispatchEvent(new Event('change'));
    const sent = http.expectOne(`${LIST}?name=my%20studio`);
    expect(sent.request.body).toBe(file);
    sent.flush(
      { detail: 'The background needs at least 1200 pixels on its shorter side' },
      { status: 422, statusText: 'Unprocessable' },
    );
    await vi.waitFor(async () => {
      await fixture.whenStable();
      expect(page.querySelector('[role=alert]')?.textContent).toContain('at least 1200 pixels');
    });
  });

  it('keeps the cymbal inside, compares sizes and switches the background on', async () => {
    await answer([background()]);
    expect(page.textContent).toContain('Switched off');
    expect(page.querySelector('.compared')).toBeNull();
    type('input[type=range]', '96');
    type('input[type=number]', '20');
    await fixture.whenStable();
    // 14 of 20 inches.
    const compared = page.querySelector<HTMLElement>('.compared')!;
    expect(parseFloat(compared.style.width)).toBeCloseTo(67.2);
    button('Save and use it').click();
    const sent = http.expectOne({ method: 'PUT', url: `${LIST}/b1` });
    expect(sent.request.body).toEqual({
      ...background().settings,
      placement: { size: 0.96, x: 0.5, y: 0.48 },
      referenceInches: 20,
      enabled: true,
    });
    sent.flush(null);
    await answer([{ ...background(), settings: sent.request.body }]);
    expect(page.textContent).toContain('In use, with true sizes');
    expect(button('Save')).toBeUndefined();
  });

  it('says when sizes are not true, and forgets changes that are not saved', async () => {
    await answer([background({ enabled: true })]);
    expect(page.textContent).toContain('without a scale');
    type('input[type=range]', '50');
    await fixture.whenStable();
    button('Cancel').click();
    await fixture.whenStable();
    expect(page.querySelector<HTMLElement>('.spot')!.style.width).toBe('80%');
  });
});
