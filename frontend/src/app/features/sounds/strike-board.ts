import { Component, ElementRef, input, output, signal, viewChild } from '@angular/core';
import { TranslatePipe } from '../../shared/i18n/i18n';

/** A point on a cymbal, as shares of its picture. */
export interface StrikePoint {
  id: string;
  name: string;
  x: number;
  y: number;
}

const STEPS: Record<string, [number, number]> = {
  ArrowLeft: [-0.01, 0],
  ArrowRight: [0.01, 0],
  ArrowUp: [0, -0.01],
  ArrowDown: [0, 0.01],
};

/** Stays on the round cymbal, wherever the finger goes. */
export function onCymbal(x: number, y: number): { x: number; y: number } {
  const [across, down] = [x - 0.5, y - 0.5];
  const shrink = Math.min(1, 0.49 / Math.max(0.49, Math.hypot(across, down)));
  const rounded = (share: number) => Math.round(1000 * (0.5 + share * shrink)) / 1000;
  return { x: rounded(across), y: rounded(down) };
}

/** Points that are dragged to where the stick strikes, or moved with the arrow keys. */
@Component({
  selector: 'cv-strike-board',
  imports: [TranslatePipe],
  templateUrl: './strike-board.html',
  styleUrl: './strike-board.scss',
})
export class StrikeBoard {
  /** The cymbal alone. Without one, a drawing stands for it. */
  readonly picture = input<string | null>(null);
  readonly points = input.required<StrikePoint[]>();
  readonly moved = output<StrikePoint>();
  readonly failed = output<void>();

  protected readonly held = signal<string | null>(null);
  private readonly face = viewChild.required<ElementRef<HTMLElement>>('face');
  /** From the finger to the middle of the point, so that it doesn't jump. */
  private grip = { x: 0, y: 0 };

  protected take(event: PointerEvent, point: StrikePoint): void {
    if (event.button !== 0) {
      return;
    }
    const at = this.shares(event);
    this.grip = { x: point.x - at.x, y: point.y - at.y };
    this.held.set(point.id);
    (event.currentTarget as HTMLElement).setPointerCapture(event.pointerId);
  }

  protected drag(event: PointerEvent, point: StrikePoint): void {
    if (this.held() === point.id) {
      const at = this.shares(event);
      this.moved.emit({ ...point, ...onCymbal(at.x + this.grip.x, at.y + this.grip.y) });
    }
  }

  protected nudge(event: KeyboardEvent, point: StrikePoint): void {
    const step = STEPS[event.key];
    if (step) {
      event.preventDefault();
      this.moved.emit({ ...point, ...onCymbal(point.x + step[0], point.y + step[1]) });
    }
  }

  private shares(event: PointerEvent): { x: number; y: number } {
    const face = this.face().nativeElement.getBoundingClientRect();
    return {
      x: (event.clientX - face.left) / face.width,
      y: (event.clientY - face.top) / face.height,
    };
  }
}
