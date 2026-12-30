import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Mode, PresentationCard } from './presentation-card';
import { ShopSounds } from './shop-sounds';
import { ExhibitDetail, ExhibitSound } from './showroom.api';

class Player {
  static made: Player[] = [];
  static refuses = false;
  currentTime = 0;
  onplaying: (() => void) | null = null;
  ontimeupdate: (() => void) | null = null;
  onended: (() => void) | null = null;
  onerror: (() => void) | null = null;
  pause = vi.fn();
  removeAttribute = vi.fn();
  play = vi.fn(() => (Player.refuses ? Promise.reject(new Error('no')) : Promise.resolve()));
  constructor(readonly address: string) {
    Player.made.push(this);
  }
}

const sound = (id: string, key: string, x: number | null, y: number | null): ExhibitSound => ({
  id,
  key,
  label: key,
  x,
  y,
  seconds: 8,
  peaks: Array.from({ length: 160 }, (_, i) => 160 - i),
});
const CRASH = sound('t1', 'CRASH_STRIKE', 0.77, 0.69);
const RIDE = [
  sound('r1', 'RIDE_BOW', 0.66, 0.53),
  sound('r2', 'RIDE_BELL', 0.5, 0.43),
  sound('r3', 'RIDE_EDGE_CRASH', 0.82, 0.7),
];

describe('PresentationCard', () => {
  let fixture: ComponentFixture<PresentationCard>;
  let page: HTMLElement;
  let moved: ReturnType<typeof vi.fn>;
  let moving: Record<'pause' | 'play' | 'cancel', ReturnType<typeof vi.fn>> & { playState: string };
  let still: boolean;
  let hush: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    Player.made = [];
    Player.refuses = false;
    still = false;
    moving = { pause: vi.fn(), play: vi.fn(), cancel: vi.fn(), playState: 'paused' };
    moved = vi.fn(() => moving);
    vi.stubGlobal('Audio', Player);
    vi.stubGlobal('matchMedia', () => ({ matches: still }));
    Element.prototype.animate = moved as never;
    hush = vi.fn();
    TestBed.configureTestingModule({ providers: [{ provide: ShopSounds, useValue: { hush } }] });
  });
  afterEach(() => vi.unstubAllGlobals());

  async function open(sounds: ExhibitSound[], more: Partial<ExhibitDetail> = {}) {
    fixture = TestBed.createComponent(PresentationCard);
    fixture.componentRef.setInput('detail', {
      exhibit: {
        id: 'c1',
        manufacturer: 'Sabian',
        productLine: 'B8',
        model: 'Thin Crash',
        type: 'CRASH',
        diameterInches: 16,
        cutOut: false,
        photo: 'p1',
      },
      stage: { photo: 'p1', x: 0.1, y: 0.1, width: 0.8, height: 0.6, rim: null },
      sounds,
      ...more,
    });
    fixture.componentRef.setInput('pictures', [
      { large: '/one', label: 'Photo 1' },
      { large: '/two', label: 'Photo 2' },
    ]);
    fixture.componentRef.setInput('index', 0);
    fixture.componentRef.setInput('mode', 'PHOTOS' satisfies Mode);
    page = fixture.nativeElement;
    await fixture.whenStable();
  }
  const button = (name: string) =>
    [...page.querySelectorAll('button')].find((each) =>
      (each.getAttribute('aria-label') ?? each.textContent!).trim().startsWith(name),
    );
  const press = async (name: string) => {
    button(name)!.click();
    await fixture.whenStable();
  };
  const heard = async (event: 'onplaying' | 'onended' | 'onerror') => {
    Player.made.at(-1)![event]!();
    await fixture.whenStable();
  };
  const choices = () =>
    [...page.querySelectorAll('.choices button')].map((each) => each.textContent!.trim());

  it('says nothing about sound where none was approved', async () => {
    await open([]);
    expect(button('Sound')).toBeUndefined();
    expect(page.querySelector('.modes, .sounds')).toBeNull();
    await press('Next photo');
    expect(page.querySelector<HTMLImageElement>('.still')!.src).toContain('/two');
    await press('Next photo');
    expect(page.querySelector('.count')!.textContent).toBe('1 / 2');
  });

  it('offers exactly what was recorded of this cymbal', async () => {
    await open([CRASH]);
    await press('Sound');
    expect(choices()).toEqual(['Crash']);
    expect(page.querySelectorAll('.strike')).toHaveLength(1);
    await open(RIDE);
    await press('Sound');
    expect(choices()).toEqual(['Bow', 'Bell', 'Edge / crash']);
    // Nothing is loaded before somebody wants to hear it.
    expect(Player.made).toHaveLength(0);
  });

  it('strikes when the sound is really heard, and not while it loads', async () => {
    await open([CRASH]);
    await press('Sound');
    await press('Play Crash');
    expect(Player.made[0].address).toBe('/api/showroom/cymbals/c1/sounds/t1');
    expect(hush).toHaveBeenLastCalledWith(true);
    expect(moved).not.toHaveBeenCalled();
    await heard('onplaying');
    expect(moved).toHaveBeenCalledTimes(2);
    const [frames] = moved.mock.calls[1];
    expect(frames.at(-1).transform).toContain(' 0.000deg)');
    await heard('onended');
    expect(hush).toHaveBeenLastCalledWith(false);
    expect(page.querySelector('.time')!.textContent).toBe('0:08 / 0:08');
    await press('Play Crash');
    expect(Player.made).toHaveLength(2);
  });

  it('pauses and goes on without another strike', async () => {
    await open([CRASH]);
    await press('Sound');
    await press('Play Crash');
    await heard('onplaying');
    await press('Pause');
    expect(Player.made[0].pause).toHaveBeenCalledOnce();
    expect(page.querySelector('.sounding')).toBeNull();
    // The cymbal stops where it is, and moves on together with its sound.
    expect(moving.pause).toHaveBeenCalledTimes(2);
    await press('Play Crash');
    expect(moving.play).toHaveBeenCalledTimes(2);
    await heard('onplaying');
    expect(Player.made).toHaveLength(1);
    expect(Player.made[0].play).toHaveBeenCalledTimes(2);
    expect(moved).toHaveBeenCalledTimes(2);
    expect(button('Pause')).toBeDefined();
  });

  it('moves nothing for those who asked for stillness', async () => {
    still = true;
    await open([CRASH]);
    await press('Sound');
    await press('Strike: Crash');
    await heard('onplaying');
    expect(moved).not.toHaveBeenCalled();
    expect(page.querySelector('.sounding')).not.toBeNull();
  });

  it('has no stick and no mark for a foot', async () => {
    await open([sound('f1', 'HIHAT_FOOT_CHICK', null, null)]);
    await press('Sound');
    expect(page.querySelector('.strike, cv-drumstick')).toBeNull();
    await press('Play Foot chick');
    await heard('onplaying');
    expect(moved).not.toHaveBeenCalled();
  });

  it('strikes and holds the cymbal where they are in the picture', async () => {
    const rim = {
      x: 0.5,
      y: 0.4,
      diameter: 0.8,
      roundness: 0.6,
      towards: 90,
      holeX: 0.5,
      holeY: 0.36,
      held: true,
    };
    const lie = { photo: 's1', x: 0.1, y: 0.2, width: 0.8, height: 0.4, rim };
    await open([sound('r3', 'RIDE_EDGE_CRASH', 0.5, 0.99)], { stage: lie });
    await press('Sound');
    // Near the lower rim, which is 0.24 widths below the middle of the ellipse.
    const mark = page.querySelector<HTMLElement>('.strike')!;
    expect(parseFloat(mark.style.left)).toBeCloseTo(50);
    expect(parseFloat(mark.style.top)).toBeCloseTo(58.8, 0);
    expect(mark.classList).not.toContain('left');
    const stick = page.querySelector<HTMLElement>('cv-drumstick')!;
    expect(stick.style.top).toBe(mark.style.top);
    const cymbal = page.querySelector<HTMLElement>('.cymbal')!;
    expect(cymbal.style.transformOrigin).toMatch(/^50(\.\d+)?% 40(\.\d+)?%/);
    expect(page.querySelector<HTMLImageElement>('.mount')!.src).toContain('/photos/s1/mount');
    await press('Play Edge / crash');
    await heard('onplaying');
    const [frames] = moved.mock.calls[1] as unknown as [{ transform: string }[]];
    const angles = frames.map((each) => Math.abs(parseFloat(each.transform.split(',').at(-1)!)));
    expect(Math.max(...angles)).toBeLessThan(3);
  });

  it('marks nothing on a photo in which nobody knows where the cymbal is', async () => {
    await open([CRASH], { stage: null });
    await press('Sound');
    expect(page.querySelector('.strike')).toBeNull();
    expect(page.querySelector<HTMLImageElement>('.still')!.src).toContain('/photos/p1');
    expect(button('Play Crash')).toBeDefined();
  });

  it('plays one at a time and stops with the photos', async () => {
    await open(RIDE);
    await press('Sound');
    await press('Bell');
    await press('Edge / crash');
    expect(Player.made[0].pause).toHaveBeenCalled();
    // A late answer of the first one changes nothing.
    Player.made[0].onplaying!();
    expect(moved).not.toHaveBeenCalled();
    await press('Photos');
    expect(Player.made[1].pause).toHaveBeenCalled();
  });

  it('is honest when a sound cannot be played, and tries again', async () => {
    Player.refuses = true;
    await open([CRASH]);
    await press('Sound');
    await press('Play Crash');
    await vi.waitFor(async () => {
      await fixture.whenStable();
      expect(page.querySelector('[role=alert]')!.textContent).toContain("can't be played");
    });
    Player.refuses = false;
    await press('Try again');
    await heard('onplaying');
    expect(page.querySelector('[role=alert]')).toBeNull();
  });

  it('fills the screen and leaves it with Escape', async () => {
    await open([]);
    await press('Full screen');
    expect(page.classList).toContain('full');
    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
    await fixture.whenStable();
    expect(page.classList).not.toContain('full');
  });
});
