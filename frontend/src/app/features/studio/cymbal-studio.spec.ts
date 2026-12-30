import { provideHttpClient, withXhr } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MediaItem } from '../media/media.api';
import { CymbalStudio } from './cymbal-studio';
import { MadePicture, StudioPhoto } from './studio.api';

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
  orientation: null,
  version: 0,
  ...change,
});

const photo = (change: Partial<StudioPhoto>): StudioPhoto => ({
  id: 's1',
  sourceId: 'm1',
  fileName: 'm1.jpg',
  status: 'NEEDS_REVIEW',
  automatic: false,
  profile: 'SINGLE_CYMBAL',
  view: null,
  choices: ['FRONT', 'ISOMETRIC', 'BACK'],
  concerns: [],
  failure: null,
  preview: 'p',
  backgrounds: [],
  noBackground: null,
  result: null,
  earlier: [],
  version: 1,
  ...change,
});

const made = (id: string, change: Partial<MadePicture> = {}): MadePicture => ({
  id,
  picture: `picture-${id}`,
  backgroundId: 'b1',
  background: 'Stage',
  backgroundPicture: 'stage',
  layout: {
    x: 0.5,
    y: 0.48,
    size: 0.7,
    rotation: 0,
    cropLeft: 0,
    cropTop: 0,
    cropSide: 0.97,
    light: 'LEFT',
  },
  seed: 7,
  trueToSize: true,
  createdAt: '2026-12-26T10:00:00Z',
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
    expect(sent.request.body).toEqual({ mediaIds: ['m2'], pair: false });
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
    const finished = photo({
      status: 'COMPOSED',
      view: 'FRONT',
      result: made('r'),
      version: 4,
    });
    await open([item('m1')], [finished]);
    expect(page.querySelector('.finished')!.getAttribute('src')).toBe('picture-r');
    expect(page.querySelector('.facts a')!.getAttribute('href')).toBe('d');
    button('Approve')!.click();
    const sent = http.expectOne('/api/studio/photos/s1/approval');
    expect(sent.request.body).toEqual({ version: 4 });
    sent.flush(null);
    await answer([photo({ ...finished, status: 'READY', version: 5 })]);
    expect(approved).toHaveBeenCalledOnce();
    expect(button('Approve')).toBeUndefined();
  });

  it('makes other pictures from the same cut-out and brings back an earlier one', async () => {
    const backgrounds = [
      { id: 'b1', name: 'Stage' },
      { id: 'b2', name: 'Studio' },
    ];
    const finished = photo({
      status: 'COMPOSED',
      view: 'FRONT',
      backgrounds,
      result: made('r2', { trueToSize: false }),
      earlier: [made('r1')],
    });
    await open([item('m1')], [finished]);
    expect(page.textContent).toContain('Not true to size');
    const url = '/api/studio/photos/s1/composition';
    const sends = async (label: string, body: object) => {
      await vi.waitFor(() => {
        fixture.detectChanges();
        expect(button(label)!.disabled).toBe(false);
      });
      button(label)!.click();
      const sent = http.expectOne(url);
      expect(sent.request.body).toEqual(body);
      sent.flush(null);
      await answer([finished]);
    };
    await sends('Another background', {});
    page.querySelector<HTMLSelectElement>('#studio-scene-s1')!.value = 'b2';
    await sends('New picture', { backgroundId: 'b2' });
    await sends('Use this one', { compositionId: 'r1' });
  });

  it('notices when the main photo was started by itself', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] });
    await open([item('m1')], []);
    vi.advanceTimersByTime(3000);
    await answer([photo({ status: 'ANALYZING', automatic: true, preview: null, choices: [] })]);
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(page.textContent).toContain('Cutting out m1.jpg');
    });
  });

  it('says why there is no picture and what was done without asking', async () => {
    await open(
      [item('m1')],
      [
        photo({
          status: 'ACCEPTED',
          view: 'FRONT',
          automatic: true,
          noBackground: 'There is no background for this kind of photo. Add one, or switch one on',
        }),
      ],
    );
    expect(page.textContent).toContain('Cut out by itself as the front');
    expect(page.textContent).toContain('There is no background for this kind of photo');
    expect(button('Make the picture')).toBeUndefined();
  });

  it('offers to take hi-hats as a pair, and only hi-hats', async () => {
    await open([item('m1')], []);
    expect(page.querySelector('.pair')).toBeNull();
    fixture.componentRef.setInput('hiHat', true);
    fixture.detectChanges();
    page.querySelector<HTMLInputElement>('.choices input')!.click();
    page.querySelector<HTMLInputElement>('.pair input')!.click();
    fixture.detectChanges();
    button('Cut out the chosen photos')!.click();
    const sent = http.expectOne({ method: 'POST', url: STUDIO });
    expect(sent.request.body).toEqual({ mediaIds: ['m1'], pair: true });
    sent.flush(null);
    await answer([photo({ profile: 'HI_HAT_PAIR_OVERLAPPED' })]);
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

  it('tells the page of photos that were accepted without a click', async () => {
    const accepted = vi.fn();
    fixture.componentInstance.accepted.subscribe(accepted);
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] });
    await open([item('m1')], [photo({ status: 'ANALYZING' })]);
    expect(accepted).not.toHaveBeenCalled();
    vi.advanceTimersByTime(3000);
    await answer([photo({ status: 'ACCEPTED', view: 'FRONT', automatic: true, version: 2 })]);
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(accepted).toHaveBeenCalledOnce();
    });
  });
});
