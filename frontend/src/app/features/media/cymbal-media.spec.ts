import { provideHttpClient, withXhr } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { CymbalMedia } from './cymbal-media';
import { MediaItem, contentTypeOf } from './media.api';

const LIST = '/api/cymbals/c1/media';
const STORAGE = 'https://bucket.example/temporary/m1?signature';

function item(change: Partial<MediaItem>): MediaItem {
  return {
    id: 'm1',
    kind: 'PHOTO',
    status: 'READY',
    fileName: 'crash.heic',
    sizeBytes: 3,
    uploadedAt: '2026-12-24T10:00:00Z',
    failure: null,
    details: {
      caption: null,
      takenOn: null,
      microphone: null,
      distance: null,
      room: null,
      technique: null,
    },
    cover: false,
    width: 10,
    height: 10,
    links: { thumbnail: 't', standard: 's', detail: 'd', original: null, download: 'o' },
    version: 0,
    ...change,
  };
}

describe('CymbalMedia', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<CymbalMedia>;
  let page: HTMLElement;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(withXhr()), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(CymbalMedia);
    fixture.componentRef.setInput('cymbalId', 'c1');
    page = fixture.nativeElement;
    fixture.detectChanges();
  });

  afterEach(() => vi.useRealTimers());

  async function answer(items: MediaItem[]): Promise<void> {
    http.expectOne(LIST).flush(items);
    await fixture.whenStable();
  }

  /** The next request appears after a few promises have settled. */
  function next(url: string) {
    return vi.waitFor(() => {
      fixture.detectChanges();
      return http.expectOne(url);
    });
  }

  function choose(file: File): void {
    const field = page.querySelector<HTMLInputElement>('input[type=file]')!;
    Object.defineProperty(field, 'files', { value: [file] });
    // Clearing the real field is not possible while its files are replaced.
    Object.defineProperty(field, 'value', { value: '', writable: true });
    field.dispatchEvent(new Event('change'));
  }

  it('sends the file straight to storage and then confirms it', async () => {
    await answer([]);
    choose(new File(['abc'], 'crash.HEIC'));

    const permission = await vi.waitFor(() => http.expectOne({ method: 'POST', url: LIST }));
    expect(permission.request.body).toEqual({
      kind: 'PHOTO',
      fileName: 'crash.HEIC',
      contentType: 'image/heic',
      sizeBytes: 3,
    });
    permission.flush({ id: 'm1', uploadUrl: STORAGE, headers: { 'Content-Type': 'image/heic' } });
    const sent = await next(STORAGE);
    expect(sent.request.method).toBe('PUT');
    expect(sent.request.headers.get('Content-Type')).toBe('image/heic');
    expect(sent.request.headers.has('X-XSRF-TOKEN')).toBe(false);
    sent.flush('');
    (await next('/api/media/m1/completion')).flush(null);
    await next(LIST);
  });

  it('keeps a refused file in sight with the reason', async () => {
    await answer([]);
    choose(new File(['abc'], 'crash.jpg'));
    (await vi.waitFor(() => http.expectOne({ method: 'POST', url: LIST }))).flush(
      { detail: 'The file can be at most 50 MB' },
      { status: 422, statusText: 'Refused' },
    );
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(page.querySelector('cv-upload-list')?.textContent).toContain('at most 50 MB');
    });
    expect(page.querySelector('cv-upload-list')?.textContent).toContain('Try again');
  });

  it('asks for the state while a picture is prepared and reloads only when it changes', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] });
    await answer([item({ status: 'PROCESSING' })]);
    expect(page.textContent).toContain('Preparing crash.heic');

    vi.advanceTimersByTime(1500);
    http.expectOne('/api/media/m1/status').flush({ status: 'PROCESSING' });
    await fixture.whenStable();
    http.expectNone(LIST);

    vi.advanceTimersByTime(1500);
    http.expectOne('/api/media/m1/status').flush({ status: 'READY' });
    (await next(LIST)).flush([item({ cover: true })]);
    await fixture.whenStable();
    expect(page.textContent).toContain('Main photo');
    vi.advanceTimersByTime(5000);
    http.expectNone('/api/media/m1/status');
  });

  it('offers nothing to add for an archived cymbal', async () => {
    fixture.componentRef.setInput('readOnly', true);
    await answer([item({})]);
    expect(page.querySelector('input[type=file]')).toBeNull();
    expect(page.querySelectorAll('section')).toHaveLength(1);
  });
});

describe('contentTypeOf', () => {
  it('trusts the extension first, because browsers often do not know the type', () => {
    expect(contentTypeOf(new File([], 'a.heic'))).toBe('image/heic');
    expect(contentTypeOf(new File([], 'a.m4a', { type: 'audio/x-m4a' }))).toBe('audio/mp4');
    expect(contentTypeOf(new File([], 'photo', { type: 'image/png' }))).toBe('image/png');
  });
});
