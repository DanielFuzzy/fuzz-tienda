import { DestroyRef } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ShopSounds } from './shop-sounds';

const node = () => {
  const made = {
    gain: {
      value: 0,
      setValueAtTime: vi.fn(),
      linearRampToValueAtTime: vi.fn(),
      cancelScheduledValues: vi.fn(),
      setTargetAtTime: vi.fn(),
    },
    start: vi.fn(),
    stop: vi.fn(),
    loop: false,
    connect: vi.fn((to: unknown) => to),
  };
  return made;
};
type Source = ReturnType<typeof node>;

/** Like a browser: silent until something is clicked. */
class Speaker {
  static made: Speaker[] = [];
  state = 'suspended';
  currentTime = 5;
  sampleRate = 8000;
  destination = {};
  sources: Source[] = [];
  constructor() {
    Speaker.made.push(this);
  }
  resume = vi.fn(async () => void (this.state = 'running'));
  suspend = vi.fn(async () => void (this.state = 'suspended'));
  createGain = node;
  createBufferSource = () => {
    const source = node();
    this.sources.push(source);
    return source;
  };
}

describe('ShopSounds', () => {
  let sounds: ShopSounds;
  let leave: () => void;
  const click = async () => {
    document.body.click();
    await settle();
  };
  const settle = () => new Promise((done) => setTimeout(done));
  const running = () => Speaker.made[0].sources.filter((each) => !each.stop.mock.calls.length);

  beforeEach(() => {
    localStorage.removeItem('fuzz-showroom.sound');
    Speaker.made = [];
    vi.stubGlobal('AudioContext', Speaker);
    vi.stubGlobal('OfflineAudioContext', undefined);
    vi.stubGlobal('matchMedia', () => ({ matches: false }));
    sounds = TestBed.inject(ShopSounds);
    // The beat itself needs a real browser.
    (sounds as unknown as { beat: Promise<object> }).beat = Promise.resolve({});
    sounds.visit({ onDestroy: (then: () => void) => (leave = then) } as unknown as DestroyRef);
  });

  afterEach(() => {
    leave();
    vi.unstubAllGlobals();
    localStorage.removeItem('fuzz-showroom.sound');
  });

  it('plays the beat only while the case is open, and only after a click', async () => {
    sounds.play(true);
    await settle();
    expect(Speaker.made).toHaveLength(0);

    await click();
    await click();
    expect(running()).toHaveLength(1);
    expect(running()[0].loop).toBe(true);

    sounds.play(false);
    expect(running()).toHaveLength(0);
    await click();
    expect(running()).toHaveLength(0);
  });

  it('is silent when switched off, and remembers that', async () => {
    await click();
    sounds.play(true);
    await settle();
    sounds.turn(false);
    expect(running()).toHaveLength(0);
    expect(localStorage.getItem('fuzz-showroom.sound')).toBe('off');
    await click();
    expect(running()).toHaveLength(0);
    sounds.turn(true);
    await settle();
    expect(running()).toHaveLength(1);
  });

  it('stops outside the shop', async () => {
    await click();
    sounds.play(true);
    await settle();
    leave();
    expect(running()).toHaveLength(0);
    sounds.play(true);
    sounds.play(false);
  });

  it('works without any sound in the browser', () => {
    vi.stubGlobal('AudioContext', undefined);
    document.body.click();
    sounds.play(true);
    sounds.lidUp();
    sounds.hold({ id: 'a', diameterInches: 18 });
    expect(Speaker.made).toHaveLength(0);
  });

  it('makes no sound that nobody asked for, and none twice', async () => {
    // Arriving with a cymbal in the hand, before any click.
    sounds.hold({ id: 'a', diameterInches: 18 });
    await click();
    const gains = vi.spyOn(Speaker.made[0], 'createGain').mockImplementation(() => {
      throw new Error('made a sound');
    });
    sounds.hold({ id: 'a', diameterInches: 18 });
    expect(() => sounds.hold(null)).toThrow('made a sound');
    sounds.hold(null);
    sounds.turn(false);
    sounds.hold({ id: 'b', diameterInches: 14 });
    sounds.lidUp();
    sounds.lidDown();
    expect(gains).toHaveBeenCalledTimes(1);
  });
});
