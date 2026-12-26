import {
  Component,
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
import { standInRow } from './row-geometry';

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

/**
 * A padded column seen from above, with cymbals standing one behind the other. It can be leafed
 * through with pointer, wheel, keys and fingers. Looking changes nothing anywhere else.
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
  protected readonly standing = computed(() => {
    const items = this.items();
    const places = standInRow(
      items.map((each) => each.diameterInches),
      this.current(),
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

  /** Returns whether there was anything to go to. */
  go(index: number, focus = false): boolean {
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
    if (Math.abs(across) >= SWIPE && Math.abs(across) > Math.abs(down)) {
      // The click that may follow does not mean the cymbal under the finger.
      this.swiped = true;
      this.go(this.current() - Math.sign(across));
    }
  }
}
