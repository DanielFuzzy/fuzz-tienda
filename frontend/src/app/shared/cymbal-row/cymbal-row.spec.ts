import { ComponentFixture, TestBed } from '@angular/core/testing';
import { CymbalRow, RowItem } from './cymbal-row';
import { VISIBLE_BEHIND, standBetween, standInRow } from './row-geometry';

const item = (id: string, picture: string | null = null): RowItem => ({
  id,
  name: `Cymbal ${id}`,
  caption: '18″',
  diameterInches: 18,
  picture,
  cutOut: false,
});

describe('the places in a row', () => {
  it('keeps something of everyone behind the chosen one in sight', () => {
    // A small one between large ones would vanish if it stood on the same floor.
    const row = standInRow([22, 10, 22, 14, 20], 0);
    const tops = row.map(
      (each) => each.y - (each.size * Math.cos((each.lean * Math.PI) / 180)) / 2,
    );
    for (let i = 1; i < tops.length; i++) {
      expect(tops[i]).toBeLessThan(tops[i - 1] - 3);
      expect(row[i].layer).toBeLessThan(row[i - 1].layer);
      expect(row[i].light).toBeLessThan(row[i - 1].light);
    }
    expect(tops.at(-1)).toBeGreaterThan(0);
  });

  it('shows diameters to scale and stays in the picture when it is crowded', () => {
    const [chosen] = standInRow([20], 0);
    expect(standInRow([10], 0)[0].size * 2).toBeCloseTo(chosen.size);
    const many = standInRow(Array(40).fill(16), 5);
    expect(many.filter((each) => each.visible)).toHaveLength(VISIBLE_BEHIND + 1);
    expect(many.slice(0, 5).some((each) => each.visible)).toBe(false);
  });
});

describe('the places in a tall picture', () => {
  const shapes = [0.6, 1, 1.12, 1.35, 1.6];

  it('never cuts off the lower rim of the chosen one, however large and however many behind it', () => {
    for (const shape of shapes) {
      for (const front of [10, 14, 16, 18, 20, 22, 24, 30]) {
        for (let behind = 0; behind <= 12; behind++) {
          const row = [front, ...Array(behind).fill(20)];
          const [chosen] = standInRow(row, 0, shape);
          expect(chosen.y + chosen.size / 2).toBeLessThanOrEqual(96.0001);
          expect(chosen.y - chosen.size / 2).toBeGreaterThan(0);
        }
      }
    }
  });

  it('keeps the largest cymbal inside the width, and the others to scale with it', () => {
    for (const shape of shapes) {
      const [largest] = standInRow([24], 0, shape);
      expect(largest.size * shape).toBeLessThanOrEqual(90.0001);
      expect(standInRow([12], 0, shape)[0].size * 2).toBeCloseTo(largest.size);
    }
    // Where the picture is wider than tall, nothing changes.
    expect(standInRow([24], 0, 0.6)[0].size).toBe(standInRow([24], 0)[0].size);
  });

  it('still shows something of each one behind a 20″ at the front', () => {
    const row = standInRow([20, 16, 18, 14, 16, 18], 0, 1.35);
    const tops = row.map(
      (each) => each.y - (each.size * Math.cos((each.lean * Math.PI) / 180)) / 2,
    );
    for (let i = 1; i < tops.length; i++) {
      expect(tops[i]).toBeLessThan(tops[i - 1] - 3);
    }
    expect(tops.at(-1)).toBeGreaterThan(0);
  });
});

describe('the places between two places', () => {
  const inches = Array(12).fill(16);

  it('are those of the row where it stands still', () => {
    expect(standBetween(inches, 2)).toEqual(standInRow(inches, 2));
  });

  it('lead from one to the next without a jump', () => {
    let before = standBetween(inches, 1);
    for (let at = 1.02; at < 3; at += 0.02) {
      const now = standBetween(inches, at);
      now.forEach((each, i) => {
        expect(Math.abs(each.y - before[i].y)).toBeLessThan(3);
        expect(Math.abs(each.shown - before[i].shown)).toBeLessThan(0.1);
      });
      before = now;
    }
  });
});

describe('CymbalRow', () => {
  let fixture: ComponentFixture<CymbalRow>;
  let page: HTMLElement;

  beforeEach(async () => {
    fixture = TestBed.createComponent(CymbalRow);
    fixture.componentRef.setInput('items', [item('a', '/a.webp'), item('b'), item('c')]);
    fixture.componentRef.setInput('current', 0);
    page = fixture.nativeElement;
    await fixture.whenStable();
  });

  const current = () => fixture.componentInstance.current();
  const cymbals = () => [...page.querySelectorAll<HTMLButtonElement>('.cymbal')];
  const pointer = (type: string, at: Partial<PointerEventInit> = {}) =>
    new PointerEvent(type, { bubbles: true, pointerType: 'mouse', ...at });

  it('only previews under the pointer, and chooses with a click', async () => {
    cymbals()[2].dispatchEvent(pointer('pointerenter'));
    await fixture.whenStable();
    expect(page.querySelector('.tag:not(.low)')!.textContent).toContain('Cymbal c');
    expect(current()).toBe(0);
    cymbals()[2].dispatchEvent(pointer('pointerleave'));
    await fixture.whenStable();
    expect(page.querySelector('.tag:not(.low)')).toBeNull();

    const opened = vi.fn();
    fixture.componentInstance.opened.subscribe(opened);
    cymbals()[2].click();
    expect(current()).toBe(2);
    expect(opened).not.toHaveBeenCalled();
    cymbals()[2].click();
    expect(opened).toHaveBeenCalledWith('c');
  });

  it('is leafed through with the keyboard, which stays on the chosen one', async () => {
    document.body.append(page);
    const press = async (key: string) => {
      page.dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true }));
      await fixture.whenStable();
    };
    await press('ArrowRight');
    expect(current()).toBe(1);
    expect(document.activeElement).toBe(cymbals()[1]);
    expect(cymbals()[1].getAttribute('aria-label')).toBe('2 of 3: Cymbal b');
    await press('End');
    await press('ArrowRight');
    expect(current()).toBe(2);
    await press('Home');
    expect(current()).toBe(0);
  });

  it('has a rail that leads from the front, at 0, to the back', () => {
    const rail = page.querySelector<HTMLInputElement>('input[type=range]')!;
    expect(rail.value).toBe('0');
    rail.value = '2';
    rail.dispatchEvent(new Event('input'));
    expect(current()).toBe(2);
  });

  it('turns with the wheel and lets the page scroll at the ends', () => {
    const roll = (deltaY: number) => {
      const event = new WheelEvent('wheel', { deltaY, cancelable: true, bubbles: true });
      Object.defineProperty(event, 'timeStamp', { value: (time += 1000) });
      page.dispatchEvent(event);
      return event.defaultPrevented;
    };
    let time = 0;
    expect(roll(-100)).toBe(false);
    expect(roll(30)).toBe(true);
    expect(current()).toBe(0);
    roll(40);
    expect(current()).toBe(1);
    roll(100);
    expect(current()).toBe(2);
    expect(roll(100)).toBe(false);
  });

  it('follows a finger across, but not one that scrolls the page', () => {
    const swipe = (clientX: number, clientY: number) => {
      cymbals()[0].dispatchEvent(pointer('pointerdown', { pointerType: 'touch' }));
      cymbals()[0].dispatchEvent(pointer('pointerup', { pointerType: 'touch', clientX, clientY }));
    };
    swipe(-90, 10);
    expect(current()).toBe(1);
    swipe(60, 200);
    expect(current()).toBe(1);
    swipe(90, 0);
    expect(current()).toBe(0);
  });

  describe('under a finger', () => {
    let time = 0;
    /** Without a layout one cymbal is one pixel, so the row gets a height: 100 px for each. */
    beforeEach(() => {
      time = 0;
      Object.defineProperty(page, 'clientHeight', { value: 100 / 0.18 });
    });

    const finger = (type: string, clientY = 0, clientX = 0, later = 200) => {
      const event = new Event(type, { bubbles: true, cancelable: true });
      Object.defineProperty(event, 'timeStamp', { value: (time += later) });
      Object.defineProperty(event, 'touches', {
        value: type === 'touchend' ? [] : [{ clientX, clientY }],
      });
      cymbals()[0].dispatchEvent(event);
      return event.defaultPrevented;
    };

    it('follows it down to the back and up to the front', async () => {
      finger('touchstart');
      expect(finger('touchmove', 120)).toBe(true);
      await fixture.whenStable();
      expect(page.querySelector('.low')!.textContent).toContain('Cymbal b');
      expect(page.querySelector('.count')!.textContent).toBe('2 of 3');
      // The page only learns where it ends.
      expect(current()).toBe(0);
      finger('touchend', 120);
      expect(current()).toBe(1);
      await vi.waitFor(() => expect(page.classList).not.toContain('moving'));

      finger('touchstart', 300);
      expect(finger('touchmove', 210)).toBe(true);
      finger('touchend');
      expect(current()).toBe(0);
    });

    it('returns after less than half of the way, and goes on after a flick', () => {
      finger('touchstart');
      finger('touchmove', 30);
      finger('touchend');
      expect(current()).toBe(0);
      finger('touchstart');
      finger('touchmove', 20, 0, 10);
      finger('touchmove', 60, 0, 10);
      finger('touchend');
      expect(current()).toBe(2);
    });

    it('leaves the page to scroll where there is no other cymbal, and sideways', () => {
      finger('touchstart', 300);
      expect(finger('touchmove', 200)).toBe(false);
      expect(finger('touchmove', 400)).toBe(false);
      finger('touchend');
      finger('touchstart');
      expect(finger('touchmove', 10, 50)).toBe(false);
      finger('touchend');
      expect(current()).toBe(0);
      fixture.componentRef.setInput('current', 2);
      finger('touchstart');
      expect(finger('touchmove', 100)).toBe(false);
    });

    it('does not take the end of a movement for a click', () => {
      const opened = vi.fn();
      fixture.componentInstance.opened.subscribe(opened);
      finger('touchstart');
      finger('touchmove', 100);
      finger('touchend');
      cymbals()[1].click();
      expect(opened).not.toHaveBeenCalled();
      cymbals()[1].dispatchEvent(pointer('pointerdown', { pointerType: 'touch' }));
      cymbals()[1].click();
      expect(opened).toHaveBeenCalledWith('b');
    });
  });

  it('never replaces a missing picture with that of another cymbal', async () => {
    const shown = () => cymbals().map((each) => each.querySelector('img')!.getAttribute('src'));
    const plain = '/case/cymbal-face.webp';
    expect(shown()).toEqual(['/a.webp', plain, plain]);
    const failed = vi.fn();
    fixture.componentInstance.pictureFailed.subscribe(failed);
    page.querySelector('img')!.dispatchEvent(new Event('error'));
    await fixture.whenStable();
    expect(failed).toHaveBeenCalled();
    expect(shown()).toEqual([plain, plain, plain]);
  });
});
