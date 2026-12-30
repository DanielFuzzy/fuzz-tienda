import { provideHttpClient, withXhr } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { CategoriesPage } from './categories-page';
import { CymbalSounds } from './cymbal-sounds';
import { LibraryRow, Recording, SoundProfile, Take } from './sounds.api';
import { SoundsPage } from './sounds-page';
import { onCymbal } from './strike-board';

const take = (id: string, more: Partial<Take> = {}): Take => ({
  id,
  number: 1,
  createdAt: '2026-12-30T10:00:00Z',
  live: false,
  from: 0.5,
  to: 4,
  gainDb: 5.5,
  peakBefore: -6.5,
  peakAfter: -1,
  noiseDb: -70,
  flags: [],
  seconds: 3.5,
  peaks: [100, 50],
  sourcePeaks: [0, 100, 50, 0],
  link: `/take-${id}`,
  ...more,
});
const recording = (more: Partial<Recording> = {}): Recording => ({
  id: 'r1',
  categoryId: 'k1',
  fileName: 'crash.wav',
  status: 'NEEDS_REVIEW',
  failure: null,
  live: false,
  captureMethod: 'UPLOAD',
  deviceLabel: null,
  microphone: null,
  audioInterface: null,
  notes: null,
  codec: 'mp3',
  sampleRate: 48000,
  bitDepth: null,
  channels: 1,
  seconds: 5,
  createdAt: '2026-12-30T10:00:00Z',
  createdBy: 'owner',
  decidedAt: null,
  decidedBy: null,
  original: '/original',
  takes: [take('t1')],
  version: 3,
  ...more,
});
const profile = (recordings: Recording[], more: Partial<SoundProfile> = {}): SoundProfile => ({
  cymbalId: 'c1',
  type: 'CRASH',
  readiness: 'NEEDS_REVIEW',
  slots: [
    {
      categoryId: 'k1',
      key: 'CRASH_STRIKE',
      label: 'Crash',
      required: true,
      x: 0.77,
      y: 0.69,
      placed: false,
      recordings,
    },
  ],
  others: [],
  unassigned: [],
  mostSeconds: 120,
  mostMegabytes: 100,
  ...more,
});

describe('the sounds of the owner', () => {
  let http: HttpTestingController;
  let page: HTMLElement;
  let fixture: ComponentFixture<unknown>;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(withXhr()), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
    URL.createObjectURL = () => 'blob:sound';
    URL.revokeObjectURL = () => undefined;
  });
  afterEach(() => {
    vi.unstubAllGlobals();
    http.verify();
  });

  const settle = async () => {
    await new Promise((done) => setTimeout(done));
    await fixture.whenStable();
  };
  const button = (name: string) =>
    [...page.querySelectorAll('button')].find((each) =>
      (each.getAttribute('aria-label') ?? each.textContent!).trim().startsWith(name),
    );
  const press = async (name: string) => {
    button(name)!.click();
    await settle();
  };
  async function answer(url: string, body: unknown, method = 'GET') {
    const request = http.expectOne((each) => each.url === url && each.method === method);
    request.flush(body as never);
    await settle();
    return request.request.body;
  }

  describe('of one cymbal', () => {
    const SOUNDS = '/api/cymbals/c1/sounds';
    async function open(state: SoundProfile, readOnly = false) {
      const made = TestBed.createComponent(CymbalSounds);
      fixture = made;
      made.componentRef.setInput('cymbalId', 'c1');
      made.componentRef.setInput('media', []);
      made.componentRef.setInput('readOnly', readOnly);
      page = made.nativeElement;
      made.detectChanges();
      await answer(SOUNDS, state);
    }

    it('has a recording cut again by itself with one press', async () => {
      await open(profile([recording()]));
      await press('Cut Crash automatically');
      expect(await answer('/api/sounds/r1/takes', null, 'POST')).toEqual({
        from: null,
        to: null,
        version: 3,
      });
      await answer(SOUNDS, profile([recording({ status: 'APPROVED' })]));
    });

    it('lets the owner drag the hit points on the picture of the cymbal', async () => {
      const [crash] = profile([]).slots;
      const slots = [
        crash,
        { ...crash, categoryId: 'k2', key: 'RIDE_BELL', label: 'Bell', x: 0.5, y: 0.43 },
        { ...crash, categoryId: 'k3', key: 'HIHAT_FOOT_CHICK', label: 'Foot', x: null, y: null },
      ];
      await open(profile([], { slots }));
      await press('Set the hit points');
      const shot = { published: true, role: 'HERO', cymbal: '/alone' };
      await answer('/api/cymbals/c1/shoots', { shoots: [{ pictures: [shot] }] });
      expect(page.querySelector('cv-strike-board img')!.getAttribute('src')).toBe('/alone');
      // Nothing strikes the foot sound.
      const points = page.querySelectorAll<HTMLElement>('cv-strike-board button');
      expect(points).toHaveLength(2);
      expect(button('Save the hit points')!.disabled).toBe(true);

      page.querySelector('.face')!.getBoundingClientRect = () => new DOMRect(100, 200, 400, 400);
      points[0].setPointerCapture = () => undefined;
      const pointer = (type: string, clientX: number, clientY: number) =>
        points[0].dispatchEvent(new MouseEvent(type, { clientX, clientY, button: 0 }));
      pointer('pointermove', 200, 300);
      // Taken a little beside its middle, it must not jump.
      pointer('pointerdown', 412, 480);
      pointer('pointermove', 204, 364);
      pointer('lostpointercapture', 204, 364);
      pointer('pointermove', 300, 300);
      points[1].dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowRight' }));
      await settle();
      expect(points[0].style.left).toBe('25%');
      await press('Save the hit points');
      expect(await answer('/api/cymbals/c1/strike-points', null, 'PUT')).toEqual({
        points: [
          { categoryId: 'k1', x: 0.25, y: 0.4 },
          { categoryId: 'k2', x: 0.51, y: 0.43 },
        ],
      });
      const placed = [{ ...slots[0], x: 0.25, y: 0.4, placed: true }, slots[1], slots[2]];
      await answer(SOUNDS, profile([], { slots: placed }));
      expect(button('Save the hit points')!.disabled).toBe(true);
      await press('Back to the usual points');
      expect(await answer('/api/cymbals/c1/strike-points', null, 'PUT')).toEqual({ points: [] });
      await answer(SOUNDS, profile([], { slots }));
      expect(points[0].style.left).toBe('77%');
      expect(button('Back to the usual points')).toBeUndefined();
    });

    it('keeps a point on the round cymbal', () => {
      expect(onCymbal(0.3, 0.6)).toEqual({ x: 0.3, y: 0.6 });
      expect(onCymbal(5, 0.5)).toEqual({ x: 0.99, y: 0.5 });
      const { x, y } = onCymbal(-1, -1);
      expect(Math.hypot(x - 0.5, y - 0.5)).toBeCloseTo(0.49, 2);
    });

    it('lets the owner compare and approve a prepared recording', async () => {
      await open(profile([recording()]));
      expect(
        [...page.querySelectorAll('.listen audio')].map((each) => each.getAttribute('src')),
      ).toEqual(['/take-t1', '/original']);
      expect(page.textContent).toContain('Volume +5.5 dB');
      expect(page.textContent).not.toContain('Visitors hear it');
      await press('Approve Crash');
      expect(await answer('/api/sounds/r1/approval', null, 'POST')).toEqual({
        takeId: 't1',
        version: 3,
      });
      await answer(
        SOUNDS,
        profile([
          recording({ status: 'APPROVED', live: true, takes: [take('t1', { live: true })] }),
        ]),
      );
      expect(page.textContent).toContain('Visitors hear it');
      expect(button('Approve Crash')).toBeUndefined();
      expect(button('Reject Crash')!.textContent).toContain('Take it off the page');
    });

    it('never claims what nobody knows', async () => {
      await open(profile([recording()]));
      const facts = [...page.querySelectorAll('dl dd')].map((each) => each.textContent!.trim());
      expect(facts).toEqual(['Uploaded file', 'Unknown', 'mp3', '48,000 Hz', 'Unknown', '1']);
      const fields = page.querySelectorAll<HTMLInputElement>('[list]');
      expect([...fields].map((each) => each.value)).toEqual(['', '']);
    });

    it('prepares another version from where the owner says', async () => {
      await open(profile([recording()]));
      const [start] = page.querySelectorAll<HTMLInputElement>('[type=range]');
      start.value = '1.25';
      start.dispatchEvent(new Event('input'));
      await settle();
      await press('Prepare it like this');
      expect(await answer('/api/sounds/r1/takes', null, 'POST')).toEqual({
        from: 1.25,
        to: 4,
        version: 3,
      });
      await answer(SOUNDS, profile([recording({ status: 'FAILED', failure: 'Broken' })]));
      expect(page.querySelector('.problem')!.textContent).toBe('Broken');
    });

    it('uploads a file only once, also when the last step has to be repeated', async () => {
      await open(profile([]));
      const field = page.querySelector<HTMLInputElement>('[type=file]')!;
      const file = new File(['sound'], 'hit.webm', { type: 'audio/webm' });
      Object.defineProperty(field, 'files', { value: [file] });
      field.dispatchEvent(new Event('change'));
      await settle();
      // Nothing is sent before it was heard.
      http.expectNone(() => true);
      await press('Use this recording');
      const about = await answer(
        '/api/cymbals/c1/media',
        { id: 'm1', uploadUrl: '/store', headers: {} },
        'POST',
      );
      expect(about).toMatchObject({ kind: 'RECORDING', contentType: 'audio/webm' });
      await answer('/store', '', 'PUT');
      await answer('/api/media/m1/completion', null, 'POST');
      http
        .expectOne({ url: SOUNDS, method: 'POST' })
        .flush(null, { status: 503, statusText: 'Busy' });
      await settle();
      await press('Send it again');
      expect(await answer(SOUNDS, { id: 'r1' }, 'POST')).toEqual({
        mediaId: 'm1',
        categoryId: 'k1',
        captureMethod: 'UPLOAD',
        deviceLabel: null,
      });
      await answer(SOUNDS, profile([recording()]));
    });

    it('explains why the microphone did not start', async () => {
      vi.stubGlobal('MediaRecorder', class {});
      const getUserMedia = vi.fn().mockRejectedValue(new DOMException('no', 'NotAllowedError'));
      Object.defineProperty(navigator, 'mediaDevices', {
        value: { getUserMedia, enumerateDevices: async () => [] },
        configurable: true,
      });
      await open(profile([]));
      // Nobody is asked before the button was pressed.
      expect(getUserMedia).not.toHaveBeenCalled();
      await press('Record Crash');
      expect(getUserMedia.mock.calls[0][0].audio).toMatchObject({
        echoCancellation: false,
        noiseSuppression: false,
        autoGainControl: false,
      });
      expect(page.querySelector('[role=alert]')!.textContent).toContain('may not use');
      Object.defineProperty(navigator, 'mediaDevices', { value: undefined, configurable: true });
    });

    it('offers no work on an archived cymbal', async () => {
      await open(profile([recording()]), true);
      expect(page.querySelector('cv-sound-capture')).toBeNull();
      expect(button('Approve Crash')).toBeUndefined();
    });
  });

  it('counts, filters and searches the library', async () => {
    const row = (cymbalId: string, more: Partial<LibraryRow>): LibraryRow => ({
      cymbalId,
      name: `Sabian ${cymbalId}`,
      type: 'CRASH',
      diameterInches: 16,
      readiness: 'NO_RECORDINGS',
      required: 1,
      approved: 0,
      waiting: 0,
      ...more,
    });
    fixture = TestBed.createComponent(SoundsPage);
    page = fixture.nativeElement;
    fixture.detectChanges();
    http
      .expectOne('/api/sounds')
      .flush([
        row('a', {}),
        row('b', { type: 'RIDE', readiness: 'NEEDS_REVIEW', required: 3, approved: 1, waiting: 2 }),
        row('c', { readiness: 'READY', approved: 1 }),
      ]);
    // The pictures are asked for as soon as the cymbals are known.
    await vi.waitFor(() => {
      fixture.detectChanges();
      http.expectOne((each) => each.url.startsWith('/api/media/covers')).flush([]);
    });
    await settle();
    const names = () => [...page.querySelectorAll('li strong')].map((each) => each.textContent);
    expect([...page.querySelectorAll('.tiles strong')].map((each) => each.textContent)).toEqual([
      '1',
      '0',
      '1',
      '1',
    ]);
    expect(page.textContent).toContain('1 of 3 approved');
    page.querySelector<HTMLButtonElement>('.tiles .NEEDS_REVIEW')!.click();
    await settle();
    expect(names()).toEqual(['Sabian b']);
    page.querySelector<HTMLButtonElement>('.tiles .NEEDS_REVIEW')!.click();
    const search = page.querySelector<HTMLInputElement>('#sound-search')!;
    search.value = 'sabian crash';
    search.dispatchEvent(new Event('input'));
    await settle();
    expect(names()).toEqual(['Sabian a', 'Sabian c']);
  });

  it('lets the owner decide what is recorded of a type', async () => {
    fixture = TestBed.createComponent(CategoriesPage);
    page = fixture.nativeElement;
    fixture.detectChanges();
    const use = (categoryId: string) => ({
      categoryId,
      required: true,
      active: true,
      x: 0.5,
      y: 0.43,
    });
    const all = {
      categories: [
        { id: 'k1', key: 'RIDE_BOW', label: 'Bow', builtIn: true },
        { id: 'k2', key: 'RIDE_BELL', label: 'Bell', builtIn: true },
      ],
      uses: [
        { type: 'RIDE', uses: [use('k1'), use('k2')] },
        { type: 'GONG', uses: [] },
      ],
    };
    await answer('/api/sound-categories', all);
    await press('Move Bell up');
    const [active, required] = page.querySelectorAll<HTMLInputElement>('li [type=checkbox]');
    required.checked = false;
    required.dispatchEvent(new Event('change'));
    expect(active.checked).toBe(true);
    await press('Save');
    const saved = http.expectOne('/api/sound-categories/types/RIDE');
    expect(saved.request.body).toEqual({
      uses: [{ ...use('k2'), required: false }, use('k1')],
    });
    saved.flush(null);
    // It is read again right away.
    await vi.waitFor(() => {
      fixture.detectChanges();
      http.expectOne('/api/sound-categories').flush(all);
    });
    await settle();
    expect(page.textContent).toContain('Saved.');
  });
});
