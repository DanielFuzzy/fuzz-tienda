import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MediaItem } from '../media/media.api';
import { DraftLabel } from './draft-label';
import { FoundCode } from './ingestion.api';

const code = (payload: string, more: Partial<FoundCode> = {}): FoundCode => ({
  payload,
  status: 'NEW',
  labelId: null,
  cymbalId: null,
  cymbalName: null,
  photos: ['p2'],
  alsoIn: [],
  unsure: false,
  ...more,
});
const photo = (id: string, status = 'READY') =>
  ({ id, status, fileName: `${id}.jpg`, links: { thumbnail: `/${id}.webp` } }) as MediaItem;

describe('DraftLabel', () => {
  let fixture: ComponentFixture<DraftLabel>;
  let http: HttpTestingController;
  let page: HTMLElement;

  async function show(found: FoundCode[], searching = false): Promise<void> {
    fixture = TestBed.createComponent(DraftLabel);
    page = fixture.nativeElement;
    fixture.componentRef.setInput('draft', 'd1');
    fixture.componentRef.setInput('photos', [photo('p1'), photo('p2')]);
    await answer(found, searching);
  }

  async function answer(found: FoundCode[], searching = false): Promise<void> {
    const request = await vi.waitFor(() => {
      fixture.detectChanges();
      return http.expectOne('/api/ingestions/d1/labels');
    });
    request.flush({ searching, found });
    await fixture.whenStable();
  }

  async function press(label: string): Promise<void> {
    const button = [...page.querySelectorAll('button')].find(
      (each) => each.textContent.trim() === label,
    );
    expect(button, label).toBeDefined();
    button!.click();
    fixture.detectChanges();
  }

  const choice = () => fixture.componentInstance.choice();
  const undecided = () => fixture.componentInstance.undecided();

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  it('shows the code with its photo, and takes it without a click', async () => {
    await show([code('FT-1')]);
    expect(page.textContent).toContain('FT-1');
    expect(page.textContent).toContain('Found in p2.jpg');
    expect(page.textContent).toContain('Will be assigned on registration');
    expect(page.querySelector('img')!.getAttribute('src')).toBe('/p2.webp');
    expect(undecided()).toBeNull();
    expect(choice()).toEqual({ payload: 'FT-1', scanned: false, checked: false });
    await press("Don't use this label");
    expect(choice()).toEqual({ payload: null, scanned: false, checked: false });
    await press('Use a label after all');
    expect(choice()!.payload).toBe('FT-1');
  });

  it('is no obstacle when there is no code', async () => {
    await show([]);
    expect(page.textContent).toContain('No QR code was found');
    expect(undecided()).toBeNull();
    expect(choice()).toBeNull();
  });

  it('never chooses one of several', async () => {
    await show([code('FT-1'), code('FT-2')]);
    expect(undecided()).toBe('Choose the QR code of this cymbal.');
    expect(choice()).toBeNull();
    page.querySelectorAll<HTMLInputElement>('input[type=radio]')[1].click();
    fixture.detectChanges();
    expect(undecided()).toBeNull();
    expect(choice()).toEqual({ payload: 'FT-2', scanned: false, checked: true });
  });

  it('asks when the photo may show another cymbal', async () => {
    await show([code('FT-1', { unsure: true })]);
    expect(undecided()).toBe('Confirm that the QR code belongs to this cymbal.');
    await press('Yes, this QR belongs to this cymbal');
    expect(choice()).toEqual({ payload: 'FT-1', scanned: false, checked: true });
  });

  it('does not use a label that is taken, lost or retired', async () => {
    await show([code('FT-1', { status: 'RETIRED', labelId: 'l1' })]);
    expect(undecided()).toBe('This QR label can’t be used. Decide how to go on.');
    await press('Check again');
    await answer([code('FT-1', { status: 'LOST', labelId: 'l1' })]);
    expect(choice()).toBeNull();
    await press('Found it');
    http.expectOne('/api/qr-labels/l1/found').flush(null);
    await answer([code('FT-1', { status: 'AVAILABLE', labelId: 'l1' })]);
    await vi.waitFor(() => expect(choice()!.payload).toBe('FT-1'));
  });

  it('waits for photos that are still being searched, and looks again afterwards', async () => {
    await show([], true);
    expect(undecided()).toBe('Wait until the photos have been searched for a QR code.');
    // Only the links are new.
    fixture.componentRef.setInput('photos', [photo('p1'), photo('p2')]);
    fixture.detectChanges();
    http.expectNone('/api/ingestions/d1/labels');
    fixture.componentRef.setInput('photos', [photo('p1'), photo('p2'), photo('p3')]);
    await answer([code('FT-1')]);
    expect(choice()!.payload).toBe('FT-1');
  });

  it('takes a code that the owner scans instead', async () => {
    await show([]);
    await press('Scan its label');
    expect(undecided()).toBe('Finish scanning the label first.');
    page.querySelector<HTMLInputElement>('#typed-code')!.value = ' FT-9 ';
    page.querySelector('form')!.dispatchEvent(new Event('submit'));
    const request = await vi.waitFor(() => http.expectOne('/api/ingestions/d1/labels/look'));
    expect(request.request.body).toEqual({ payload: ' FT-9 ' });
    request.flush(code(' FT-9 ', { photos: [] }));
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(choice()).toEqual({ payload: ' FT-9 ', scanned: true, checked: false });
    });
    expect(page.textContent).toContain('Scanned by you');
  });
});
