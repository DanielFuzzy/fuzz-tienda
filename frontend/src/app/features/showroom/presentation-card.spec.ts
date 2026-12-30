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
  let still: boolean;
  let hush: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    Player.made = [];
    Player.refuses = false;
    still = false;
    moved = vi.fn();
    vi.stubGlobal('Audio', Player);
    vi.stubGlobal('matchMedia', () => ({ matches: still }));
    HTMLElement.prototype.animate = moved as never;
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
      stage: { photo: 'p1', x: 0.1, y: 0.1, width: 0.8, height: 0.6 },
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
    expect(frames.at(-1).transform).toContain('rotateX(0deg)');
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
    await press('Play Crash');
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
    expect(page.querySelector('.strike, .tip')).toBeNull();
    await press('Play Foot chick');
    await heard('onplaying');
    expect(moved).not.toHaveBeenCalled();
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
