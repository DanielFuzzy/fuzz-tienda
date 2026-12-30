import { provideHttpClient, withXhr } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { CymbalPhotoshoots } from './cymbal-shoots';
import { CymbalShoots, Shoot, ShootAngle, ShootPicture } from './shoots.api';

const picture = (id: string, more: Partial<ShootPicture> = {}): ShootPicture => ({
  id,
  role: 'HERO',
  number: 1,
  photoId: 'p1',
  status: 'REVIEW',
  failure: null,
  stand: 'BOOM',
  published: false,
  large: `/large-${id}`,
  small: `/small-${id}`,
  cymbal: `/cymbal-${id}`,
  box: null,
  scenery: null,
  angle: null,
  lightMatches: true,
  ...more,
});
const shoot = (more: Partial<Shoot> = {}): Shoot => ({
  id: 's1',
  style: 'DARK_PREMIUM',
  sceneId: null,
  stand: 'BOOM',
  status: 'DRAFT',
  failure: null,
  live: false,
  createdAt: '2026-12-30T10:00:00Z',
  pictures: [picture('h1', { status: 'PLANNED', large: null, small: null })],
  version: 2,
  ...more,
});
const STEEP: ShootAngle = {
  elevation: 82,
  fit: 'POOR',
  holeFound: true,
  light: 'LEFT',
  warmth: 'NEUTRAL',
};
const state = (shoots: Shoot[], painter = false): CymbalShoots => ({
  painter: { available: painter, provider: 'OpenAI' },
  suggested: 'CLEAN_STUDIO',
  photos: [
    {
      id: 'p1',
      view: 'FRONT',
      preview: '/p1',
      roles: ['HERO', 'ALTERNATE', 'DETAIL', 'PLAYING'],
      angle: STEEP,
    },
  ],
  shoots,
});
const ROOM = {
  id: 'room',
  style: 'DARK_PREMIUM',
  origin: 'BUILT_IN',
  createdAt: '',
  picture: null,
};

describe('CymbalPhotoshoots', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<CymbalPhotoshoots>;
  let page: HTMLElement;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(withXhr()), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  const settle = async () => {
    await new Promise((done) => setTimeout(done));
    await fixture.whenStable();
  };
  async function loaded(all: CymbalShoots) {
    http.expectOne('/api/cymbals/c1/shoots').flush(all);
    http.expectOne('/api/studio/scenes').flush([ROOM]);
    await settle();
  }
  async function open(all: CymbalShoots) {
    fixture = TestBed.createComponent(CymbalPhotoshoots);
    fixture.componentRef.setInput('cymbalId', 'c1');
    fixture.componentRef.setInput('media', []);
    page = fixture.nativeElement;
    fixture.detectChanges();
    await loaded(all);
  }
  const button = (name: string) =>
    [...page.querySelectorAll('button')].find((each) =>
      (each.getAttribute('aria-label') ?? each.textContent!).trim().startsWith(name),
    );
  const press = async (name: string) => {
    button(name)!.click();
    await settle();
  };
  const sent = (url: string) => {
    const request = http.expectOne({ url, method: 'POST' });
    request.flush(null);
    return request.request.body;
  };

  it('needs an accepted photo first', async () => {
    await open({ ...state([]), photos: [] });
    expect(page.textContent).toContain('Cut out and accept at least one photo');
    expect(button('Dark premium studio')).toBeUndefined();
  });

  it('says that rooms cannot be painted without a key, and works with what is there', async () => {
    await open(state([shoot()]));
    expect(page.textContent).toContain('no OpenAI key is set up');
    const [there, paint] = page.querySelectorAll<HTMLInputElement>('[type=radio]');
    expect([there.checked, paint.disabled]).toEqual([true, true]);
    // The back was never photographed, so there is nothing to choose.
    expect(page.querySelector('#role-REVERSE')).toBeNull();
    await press('Make the pictures');
    expect(sent('/api/studio/shoots/s1/start')).toEqual({ sceneId: 'room', version: 2 });
    await settle();
    await loaded(state([shoot({ status: 'CANCELLED' })]));
  });

  it('pays for a new room only when it was chosen', async () => {
    await open(state([shoot()], true));
    const [there, paint] = page.querySelectorAll<HTMLInputElement>('[type=radio]');
    expect(there.checked).toBe(true);
    paint.click();
    await settle();
    await press('Make the pictures');
    expect(sent('/api/studio/shoots/s1/start')).toEqual({ sceneId: null, version: 2 });
    await settle();
    // It went wrong. The owner reads why, and trying again costs nothing unless chosen.
    const failure = 'The cymbal is too small in this photo. Use the original from the camera';
    const pictures = [picture('h1', { status: 'FAILED', failure, large: null, small: null })];
    await loaded(state([shoot({ status: 'FAILED', pictures })], true));
    expect(page.querySelector('.problem')!.textContent).toContain(`Main picture: ${failure}`);
    expect(page.querySelector<HTMLInputElement>('[type=radio]')!.checked).toBe(true);
  });

  it('approves single pictures and publishes them in a step of its own', async () => {
    const made = shoot({ status: 'REVIEW', pictures: [picture('h1')] });
    await open(state([made]));
    expect(button('Show the approved')).toBeUndefined();
    await press('Approve Main picture');
    expect(sent('/api/studio/shoots/s1/pictures/h1/approval')).toEqual({ version: 2 });
    await settle();
    const approved = { ...made, status: 'PARTIALLY_APPROVED' as const, version: 3 };
    await loaded(state([{ ...approved, pictures: [picture('h1', { status: 'APPROVED' })] }]));
    expect(page.textContent).not.toContain('Visitors see it');
    await press('Show the approved');
    expect(sent('/api/studio/shoots/s1/publication')).toEqual({ version: 3 });
    await settle();
    await loaded(
      state([
        shoot({
          status: 'APPROVED',
          live: true,
          pictures: [picture('h1', { status: 'APPROVED', published: true })],
        }),
      ]),
    );
    expect(page.textContent).toContain('Visitors see it');
  });

  it('shows the latest version and keeps the earlier ones', async () => {
    await open(
      state([
        shoot({
          status: 'REVIEW',
          pictures: [picture('h1', { status: 'REJECTED' }), picture('h2', { number: 2 })],
        }),
      ]),
    );
    expect(page.querySelector('li > a img')!.getAttribute('src')).toBe('/small-h2');
    expect(page.querySelector('details img')!.getAttribute('src')).toBe('/small-h1');
    await press('Make Main picture again');
    expect(sent('/api/studio/shoots/s1/pictures')).toEqual({
      role: 'HERO',
      photoId: 'p1',
      version: 2,
    });
    await settle();
    await loaded(state([]));
  });

  it('says openly when the photos lack a good angle for the sound scene', async () => {
    const scene = picture('x1', {
      role: 'PLAYING',
      angle: { ...STEEP, elevation: 64, fit: 'CLOSE' },
      stand: 'NONE',
      lightMatches: false,
    });
    await open(state([shoot({ status: 'REVIEW', sceneId: 'room', pictures: [scene] })]));
    expect(page.textContent).toContain('from quite high above (64°)');
    expect(page.textContent).toContain('No stand is shown');
    expect(page.textContent).toContain('does not suit this studio');
  });

  it('adds a sound scene to a photoshoot from before there were any', async () => {
    const pictures = [
      picture('h1', { status: 'APPROVED' }),
      picture('x0', { role: 'PLAYING', status: 'NOT_AVAILABLE', photoId: null }),
    ];
    await open(state([shoot({ status: 'APPROVED', sceneId: 'room', pictures })]));
    const add = [...page.querySelectorAll('button')].find((each) =>
      each.textContent!.includes('Make the sound scene'),
    )!;
    add.click();
    expect(sent('/api/studio/shoots/s1/pictures')).toEqual({
      role: 'PLAYING',
      photoId: 'p1',
      version: 2,
    });
    await settle();
    await loaded(state([shoot()]));
  });
});
