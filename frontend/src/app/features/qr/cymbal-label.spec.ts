import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { CymbalLabel } from './cymbal-label';

const LABEL = {
  id: 'l1',
  origin: 'PREPRINTED',
  status: 'ASSIGNED',
  publicCode: null,
  payload: 'TAG-1',
  cymbal: { id: 'c1', displayName: 'Paiste 2002 Crash 18″', archived: false },
  registeredAt: '2026-01-01T00:00:00Z',
};

describe('CymbalLabel', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<CymbalLabel>;
  let page: HTMLElement;

  async function open(label: object | null): Promise<void> {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(CymbalLabel);
    fixture.componentRef.setInput('cymbalId', 'c1');
    page = fixture.nativeElement;
    fixture.detectChanges();
    http.expectOne('/api/cymbals/c1/qr-label').flush(label);
    await fixture.whenStable();
  }

  async function click(label: string): Promise<void> {
    [...page.querySelectorAll('button')].find((b) => b.textContent.trim() === label)!.click();
    await fixture.whenStable();
  }

  async function type(content: string): Promise<void> {
    page.querySelector<HTMLInputElement>('#typed-code')!.value = content;
    await click('Use this content');
  }

  it('links an exact scanned code only after confirmation', async () => {
    await open(null);
    await click('Use an existing QR');
    await type(' https://tags.example/42 ');

    const lookup = http.expectOne('/api/qr-labels/resolve');
    expect(lookup.request.body).toEqual({ payload: ' https://tags.example/42 ' });
    lookup.flush({ code: 'unknown_code' }, { status: 404, statusText: 'Not Found' });
    await vi.waitFor(() => expect(page.textContent).toContain('Link to this cymbal'));
    http.expectNone('/api/cymbals/c1/qr-label/scanned');

    await click('Link to this cymbal');
    expect(http.expectOne('/api/cymbals/c1/qr-label/scanned').request.body).toEqual({
      payload: ' https://tags.example/42 ',
      previousLabel: null,
    });
  });

  it('refuses a code that identifies another cymbal', async () => {
    await open(null);
    await click('Use an existing QR');
    await type('TAG-1');
    http
      .expectOne('/api/qr-labels/resolve')
      .flush({ ...LABEL, cymbal: { ...LABEL.cymbal, id: 'c2' } });

    await vi.waitFor(() =>
      expect(page.querySelector('[role=alert]')?.textContent).toContain(
        'already identifies Paiste 2002 Crash 18″',
      ),
    );
    expect(page.textContent).not.toContain('Link to this cymbal');
  });

  it('asks what happened to the old label when replacing it', async () => {
    await open(LABEL);
    await click('Replace');
    const fate = page.querySelector<HTMLSelectElement>('#label-fate')!;
    fate.value = 'LOST';
    fate.dispatchEvent(new Event('change'));
    await click('Generate a QR label');
    expect(http.expectOne('/api/cymbals/c1/qr-label/generated').request.body).toEqual({
      previousLabel: 'LOST',
    });
  });
});
