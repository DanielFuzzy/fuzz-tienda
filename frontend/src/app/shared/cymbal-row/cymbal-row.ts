import {
  Component,
  DestroyRef,
  ElementRef,
  computed,
  inject,
  input,
  linkedSignal,
  model,
  output,
  signal,
} from '@angular/core';
import { TranslatePipe } from '../i18n/i18n';
import { standBetween } from './row-geometry';

/** Only what can be seen, so that private and public pages can use the same picture. */
export interface RowItem {
  id: string;
  name: string;
  /** A short line below the name. */
  caption: string;
  diameterInches: number;
  /** A picture of exactly this cymbal, or null. */
  picture: string | null;
  /** Whether it shows the cymbal alone. Otherwise the middle of the photo is shown. */
  cutOut: boolean;
}

let created = 0;
/** How far a wheel turns, or a finger moves, for one cymbal. In pixels. */
const WHEEL_STEP = 60;
const SWIPE = 40;
/** A trackpad keeps rolling for a while. In milliseconds. */
const WHEEL_PAUSE = 140;
/** How far a finger drags for one cymbal, as a share of the height of the picture. */
const DRAG_STEP = 0.18;
/** Below this, a finger has not decided yet where it goes. In pixels. */
const UNDECIDED = 4;
/** How long a flick goes on, and how much of the last movement counts for it. In milliseconds. */
const FLICK = 180;
const RECENT = 100;

/** Who has moved a row once needs no hint any more, until the page is loaded again. */
let learned = false;

/**
 * A padded column seen from above, with cymbals standing one behind the other. It can be leafed
 * through with pointer, wheel, keys and fingers. It follows a finger up and down. Looking changes nothing anywhere else.
 */
@Component({
  selector: 'cv-cymbal-row',
  imports: [TranslatePipe],
  templateUrl: './cymbal-row.html',
  styleUrl: './cymbal-row.scss',
  host: {
    role: 'group',
    '(wheel)': 'roll($event)',
    '(keydown)': 'press($event)',
    '(pointerdown)': 'touch($event)',
    '(pointerup)': 'release($event)',
    '(pointercancel)': 'touched = null',
    '(touchstart)': 'hold($event)',
    '(touchmove)': 'drag($event)',
    '(touchend)': 'letGo()',
    '(touchcancel)': 'letGo()',
    '[class.moving]': 'position() !== null',
    '[class.settling]': '!settled()',
  },
})
export class CymbalRow {
  private readonly host: ElementRef<HTMLElement> = inject(ElementRef);

  /** The first one stands at the front. */
  readonly items = input.required<readonly RowItem[]>();
  readonly current = model.required<number>();
  readonly frontLabel = input('');
  readonly backLabel = input('');
  /** The chosen one was clicked again. */
  readonly opened = output<string>();
  /** A picture could not be loaded. Links to pictures can expire. */
  readonly pictureFailed = output();

  protected readonly prefix = `row-${++created}-`;
  protected readonly peeked = signal<number | null>(null);
  protected readonly broken = linkedSignal<readonly RowItem[], ReadonlySet<string>>({
    source: this.items,
    computation: () => new Set<string>(),
  });
  /** Where the row is while a finger moves it or it glides on. Null while it stands still. */
  protected readonly position = signal<number | null>(null);
  private readonly place = computed(() =>
    Math.max(0, Math.min(this.position() ?? this.current(), this.items().length - 1)),
  );
  /** The one that is nearest to the front. While the row moves, the page still shows the last. */
  protected readonly front = computed(() => Math.round(this.place()));
  protected readonly passing = computed(() =>
    this.position() === null ? null : (this.items()[this.front()] ?? null),
  );
  protected readonly hint = signal(!learned);
  /** Its height divided by its width. Null until it has been measured. */
  protected readonly shape = signal<number | null>(null);
  /** Only once its first places have been drawn do the cymbals glide to new ones. */
  protected readonly settled = signal(false);
  protected readonly standing = computed(() => {
    const items = this.items();
    const places = standBetween(
      items.map((each) => each.diameterInches),
      this.place(),
      this.shape() ?? 1,
    );
    return items.map((item, i) => ({ item, at: places[i] }));
  });
  protected readonly peekedItem = computed(() => {
    const index = this.peeked();
    return index === null || index === this.current() ? null : (this.items()[index] ?? null);
  });
  /** Just above the cymbal, once that has been lifted. */
  protected readonly tagHeight = computed(() => {
    const at = this.standing()[this.peeked() ?? 0]?.at;
    return at ? at.y - (at.size * 0.83) / 2 - 9 : 0;
  });

  protected touched: { x: number; y: number } | null = null;
  private swiped = false;
  private rolled = 0;
  private lastStep = 0;
  private held: { x: number; y: number; place: number; step: number; drags: boolean } | null = null;
  private trail: { y: number; at: number }[] = [];
  private frame = 0;

  constructor() {
    const destroyed = inject(DestroyRef);
    destroyed.onDestroy(() => cancelAnimationFrame(this.frame));
    if (typeof ResizeObserver !== 'undefined') {
      const measure = new ResizeObserver(([entry]) => {
        const { width, height } = entry.contentRect;
        if (width && height) {
          this.shape.set(height / width);
          if (!this.settled()) {
            requestAnimationFrame(() => requestAnimationFrame(() => this.settled.set(true)));
          }
        }
      });
      measure.observe(this.host.nativeElement);
      destroyed.onDestroy(() => measure.disconnect());
    }
  }

  /** Returns whether there was anything to go to. */
  go(index: number, focus = false): boolean {
    this.stop();
    const there = index >= 0 && index < this.items().length && index !== this.current();
    if (there) {
      this.peeked.set(null);
      this.current.set(index);
      if (focus) {
        this.focus();
      }
    }
    return there;
  }

  /** Puts the keyboard on the chosen cymbal. */
  focus(): void {
    const cymbals = this.host.nativeElement.querySelectorAll<HTMLElement>('.cymbal');
    cymbals[this.current()]?.focus({ preventScroll: true });
  }

  protected peek(event: PointerEvent, index: number): void {
    if (event.pointerType !== 'touch') {
      this.peeked.set(index);
    }
  }

  protected choose(index: number): void {
    if (this.swiped) {
      this.swiped = false;
      return;
    }
    if (!this.go(index)) {
      this.opened.emit(this.items()[index].id);
    }
  }

  protected fail(picture: string): void {
    this.broken.update((before) => new Set([...before, picture]));
    this.pictureFailed.emit();
  }

  protected press(event: KeyboardEvent): void {
    this.swiped = false;
    if ((event.target as HTMLElement).tagName === 'INPUT') {
      return;
    }
    const last = this.items().length - 1;
    const goal = {
      ArrowRight: this.current() + 1,
      ArrowUp: this.current() + 1,
      ArrowLeft: this.current() - 1,
      ArrowDown: this.current() - 1,
      Home: 0,
      End: last,
    }[event.key];
    if (goal !== undefined) {
      event.preventDefault();
      this.go(goal, true);
    }
  }

  /** Beyond the first and the last cymbal, the wheel scrolls the page as usual. */
  protected roll(event: WheelEvent): void {
    const way = Math.abs(event.deltaX) > Math.abs(event.deltaY) ? event.deltaX : event.deltaY;
    const goal = this.current() + Math.sign(way);
    if (event.ctrlKey || goal < 0 || goal >= this.items().length) {
      this.rolled = 0;
      if (event.timeStamp - this.lastStep < 2 * WHEEL_PAUSE) {
        event.preventDefault();
      }
      return;
    }
    event.preventDefault();
    this.rolled = Math.sign(this.rolled) === Math.sign(way) ? this.rolled + way : way;
    if (Math.abs(this.rolled) >= WHEEL_STEP && event.timeStamp - this.lastStep >= WHEEL_PAUSE) {
      this.rolled = 0;
      this.lastStep = event.timeStamp;
      this.go(goal);
    }
  }

  protected touch(event: PointerEvent): void {
    this.swiped = false;
    this.touched =
      event.pointerType === 'mouse' || (event.target as HTMLElement).tagName === 'INPUT'
        ? null
        : { x: event.clientX, y: event.clientY };
  }

  protected release(event: PointerEvent): void {
    if (!this.touched) {
      return;
    }
    const across = event.clientX - this.touched.x;
    const down = event.clientY - this.touched.y;
    this.touched = null;
    if (this.held?.drags) {
      return;
    }
    if (Math.abs(across) >= SWIPE && Math.abs(across) > Math.abs(down)) {
      // The click that may follow does not mean the cymbal under the finger.
      this.swiped = true;
      this.go(this.current() - Math.sign(across));
    }
  }

  /** A finger on a row that still glides stops it. */
  protected hold(event: TouchEvent): void {
    if (event.touches.length > 1 || (event.target as HTMLElement).tagName === 'INPUT') {
      this.letGo();
      return;
    }
    const { clientX: x, clientY: y } = event.touches[0];
    const step = this.host.nativeElement.clientHeight * DRAG_STEP || 1;
    const drags = this.position() !== null;
    cancelAnimationFrame(this.frame);
    this.held = { x, y, place: this.place(), step, drags };
    this.trail = [{ y, at: event.timeStamp }];
  }

  /**
   * Down brings the next one from the back, up returns to the one before. Where there is no other,
   * the finger scrolls the page, which the browser allows only from the start of a movement.
   */
  protected drag(event: TouchEvent): void {
    const held = this.held;
    if (!held) {
      return;
    }
    const { clientX: x, clientY: y } = event.touches[0];
    const last = this.items().length - 1;
    if (!held.drags) {
      const across = Math.abs(x - held.x);
      const down = y - held.y;
      if (Math.max(across, Math.abs(down)) < UNDECIDED) {
        return;
      }
      const goal = held.place + Math.sign(down);
      if (across > Math.abs(down) || goal < 0 || goal > last || !event.cancelable) {
        this.held = null;
        return;
      }
      held.drags = true;
      this.peeked.set(null);
    }
    event.preventDefault();
    this.trail = [
      ...this.trail.filter((each) => event.timeStamp - each.at <= RECENT),
      { y, at: event.timeStamp },
    ];
    this.position.set(Math.max(0, Math.min(held.place + (y - held.y) / held.step, last)));
  }

  protected letGo(): void {
    const held = this.held;
    this.held = null;
    const from = this.position();
    if (!held?.drags || from === null) {
      return;
    }
    // The click that may follow does not mean the cymbal under the finger.
    this.swiped = true;
    learned = true;
    this.hint.set(false);
    const first = this.trail[0];
    const end = this.trail[this.trail.length - 1];
    const speed = end.at > first.at ? (end.y - first.y) / (end.at - first.at) : 0;
    const goal = Math.round(from + (speed * FLICK) / held.step);
    this.glide(from, Math.max(0, Math.min(goal, this.items().length - 1)));
  }

  /** The page learns at once where it ends, and only once for each movement. */
  private glide(from: number, to: number): void {
    this.current.set(to);
    if (from === to || matchMedia('(prefers-reduced-motion: reduce)').matches) {
      this.position.set(null);
      return;
    }
    const time = Math.min(700, 220 + 90 * Math.abs(to - from));
    let start: number | null = null;
    const move = (now: number) => {
      start ??= now;
      const left = 1 - Math.min(1, (now - start) / time);
      this.position.set(left ? to + (from - to) * left ** 3 : null);
      if (left) {
        this.frame = requestAnimationFrame(move);
      }
    };
    this.frame = requestAnimationFrame(move);
  }

  private stop(): void {
    cancelAnimationFrame(this.frame);
    this.position.set(null);
  }
}
