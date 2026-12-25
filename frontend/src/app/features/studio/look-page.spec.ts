import { provideHttpClient, withXhr } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { LookPage } from './look-page';
import { LookPartView } from './studio.api';

const LOOK = '/api/studio/look';

describe('LookPage', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<LookPage>;
  let page: HTMLElement;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(withXhr()), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(LookPage);
    page = fixture.nativeElement;
    fixture.detectChanges();
  });

  async function answer(parts: LookPartView[]): Promise<void> {
    (await vi.waitFor(() => http.expectOne({ method: 'GET', url: LOOK }))).flush(parts);
    await fixture.whenStable();
  }

  it('sends a chosen background and shows why it was refused', async () => {
    await answer([]);
    const input = page.querySelector<HTMLInputElement>('input[type=file]')!;
    const file = new File(['x'], 'studio.jpg', { type: 'image/jpeg' });
    Object.defineProperty(input, 'files', { value: [file] });
    input.dispatchEvent(new Event('change'));
    const sent = http.expectOne({ method: 'PUT', url: `${LOOK}/STRAIGHT` });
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

  it('keeps the cymbal inside the picture and saves its place', async () => {
    const placement = { x: 0.5, y: 0.45, size: 0.8 };
    await answer([{ part: 'STRAIGHT', picture: 'p', placement }]);
    const size = page.querySelector<HTMLInputElement>('input[type=range]')!;
    size.value = '96';
    size.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    [...page.querySelectorAll('button')]
      .find((each) => each.textContent?.includes('Save the position'))!
      .click();
    const sent = http.expectOne(`${LOOK}/STRAIGHT/placement`);
    expect(sent.request.body).toEqual({ size: 0.96, x: 0.5, y: 0.48 });
    sent.flush(null);
    await answer([{ part: 'STRAIGHT', picture: 'p', placement: sent.request.body }]);
    expect(page.textContent).not.toContain('Save the position');
  });
});
