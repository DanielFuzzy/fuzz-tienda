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
    playbackRate: { value: 1 },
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
  decodeAudioData = vi.fn(async () => ({}));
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
  const running = () =>
    Speaker.made[0].sources.filter((each) => each.loop && !each.stop.mock.calls.length);
  /** Sizes are heard in the speed. */
  const effects = () =>
    Speaker.made[0].sources.filter((each) => !each.loop).map((each) => each.playbackRate.value);

  beforeEach(() => {
    localStorage.removeItem('fuzz-showroom.sound');
    Speaker.made = [];
    vi.stubGlobal('AudioContext', Speaker);
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => ({ ok: true, arrayBuffer: async () => new ArrayBuffer(1) })),
    );
    vi.stubGlobal('matchMedia', () => ({ matches: false }));
    sounds = TestBed.inject(ShopSounds);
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
    sounds.hold({ id: 'a', diameterInches: 17 });
    await click();
    sounds.hold({ id: 'a', diameterInches: 17 });
    await settle();
    expect(effects()).toEqual([]);

    // One goes back, a smaller one comes out and sounds higher.
    sounds.hold({ id: 'b', diameterInches: 14 });
    await settle();
    expect(effects()).toEqual([1, expect.closeTo(1.1, 1)]);
    sounds.hold(null);
    sounds.hold(null);
    await settle();
    expect(effects()).toHaveLength(3);

    sounds.turn(false);
    sounds.hold({ id: 'b', diameterInches: 14 });
    sounds.lidUp();
    sounds.lidDown();
    await settle();
    expect(effects()).toHaveLength(3);
  });

  it('loads each recording once, and does without the missing ones', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => ({ ok: false, status: 404 })),
    );
    await click();
    sounds.play(true);
    sounds.lidUp();
    await click();
    expect(fetch).toHaveBeenCalledTimes(5);
    expect(Speaker.made[0].sources).toHaveLength(0);
  });

  it('is quiet while a cymbal is listened to, and goes on afterwards', async () => {
    sounds.play(true);
    await click();
    expect(running()).toHaveLength(1);
    sounds.hush(true);
    await click();
    expect(running()).toHaveLength(0);
    sounds.hush(false);
    await settle();
    expect(running()).toHaveLength(1);
  });
});
