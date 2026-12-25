import { provideHttpClient, withXhr } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MediaItem } from '../media/media.api';
import { CymbalStudio } from './cymbal-studio';
import { StudioPhoto } from './studio.api';

const STUDIO = '/api/cymbals/c1/studio';

const item = (id: string, change: Partial<MediaItem> = {}): MediaItem => ({
  id,
  kind: 'PHOTO',
  status: 'READY',
  fileName: `${id}.jpg`,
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
});

const photo = (change: Partial<StudioPhoto>): StudioPhoto => ({
  id: 's1',
  sourceId: 'm1',
  fileName: 'm1.jpg',
  status: 'NEEDS_REVIEW',
  view: null,
  choices: ['FRONT', 'ISOMETRIC', 'BACK'],
  concerns: [],
  failure: null,
  preview: 'p',
  result: null,
  version: 1,
  ...change,
});

describe('CymbalStudio', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<CymbalStudio>;
  let page: HTMLElement;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(withXhr()), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(CymbalStudio);
    fixture.componentRef.setInput('cymbalId', 'c1');
    page = fixture.nativeElement;
  });

  afterEach(() => vi.useRealTimers());

  async function open(media: MediaItem[], photos: StudioPhoto[], available = true): Promise<void> {
    fixture.componentRef.setInput('media', media);
    fixture.detectChanges();
    await answer(photos, available);
  }

  async function answer(photos: StudioPhoto[], available = true): Promise<void> {
    const request = await vi.waitFor(() => http.expectOne({ method: 'GET', url: STUDIO }));
    request.flush({ available, photos });
    await vi.waitFor(async () => {
      await fixture.whenStable();
      fixture.detectChanges();
    });
  }

  const button = (label: string) =>
    [...page.querySelectorAll('button')].find((each) => each.textContent?.trim() === label);

  it('stays out of sight until the service has been set up', async () => {
    await open([item('m1')], [], false);
    expect(page.querySelector('section')).toBeNull();
  });

  it('offers finished photos that are not on their way, and sends the chosen ones', async () => {
    const media = [
      item('m1'),
      item('m2'),
      item('m3', { status: 'PROCESSING' }),
      item('m4', { kind: 'RECORDING' }),
      item('m5', { kind: 'INSPECTION' }),
    ];
    await open(media, [photo({})]);
    const boxes = page.querySelectorAll<HTMLInputElement>('input[type=checkbox]');
    expect(boxes).toHaveLength(2);
    expect(button('Cut out the chosen photos')!.disabled).toBe(true);
    boxes[0].click();
    fixture.detectChanges();
    button('Cut out the chosen photos')!.click();
    const sent = http.expectOne({ method: 'POST', url: STUDIO });
    expect(sent.request.body).toEqual({ mediaIds: ['m2'] });
    sent.flush(null);
    await answer([photo({})]);
  });

  it('accepts only after the owner has said what the photo shows', async () => {
    await open([item('m1')], [photo({ concerns: ['HOLE_NOT_FOUND'] })]);
    expect(page.textContent).toContain('hole in the middle was not found');
    expect(button('Accept')!.disabled).toBe(true);
    const select = page.querySelector('select')!;
    select.value = 'BACK';
    select.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    button('Accept')!.click();
    const sent = http.expectOne('/api/studio/photos/s1/acceptance');
    expect(sent.request.body).toEqual({ view: 'BACK', version: 1 });
    sent.flush(null);
    await answer([photo({ status: 'ACCEPTED', view: 'BACK', version: 2 })]);
    expect(page.textContent).toContain('Cut-out accepted');
    expect(button('Accept')).toBeUndefined();
  });

  it('approves a finished picture and tells the page', async () => {
    const approved = vi.fn();
    fixture.componentInstance.approved.subscribe(approved);
    const finished = photo({ status: 'COMPOSED', view: 'FRONT', result: 'r', version: 4 });
    await open([item('m1')], [finished]);
    expect(page.querySelector('.finished')!.getAttribute('src')).toBe('r');
    expect(page.querySelector('.facts a')!.getAttribute('href')).toBe('d');
    button('Approve')!.click();
    const sent = http.expectOne('/api/studio/photos/s1/approval');
    expect(sent.request.body).toEqual({ version: 4 });
    sent.flush(null);
    await answer([photo({ ...finished, status: 'READY', version: 5 })]);
    expect(approved).toHaveBeenCalledOnce();
    expect(button('Approve')).toBeUndefined();
    expect(button('Make it again')).toBeDefined();
  });

  it('asks again while a photo is being cut out', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] });
    await open([item('m1')], [photo({ status: 'ANALYZING', preview: null, choices: [] })]);
    expect(page.textContent).toContain('Cutting out m1.jpg');
    vi.advanceTimersByTime(3000);
    await answer([photo({ view: 'ISOMETRIC' })]);
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(page.querySelector('select')?.value).toBe('ISOMETRIC');
    });
    vi.advanceTimersByTime(9000);
    http.expectNone(STUDIO);
  });
});
