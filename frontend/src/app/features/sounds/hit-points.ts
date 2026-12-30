import { Component, computed, inject, input, linkedSignal, output, signal } from '@angular/core';
import { TranslatePipe } from '../../shared/i18n/i18n';
import { CymbalAlone, ShootsApi } from '../studio/shoots.api';
import { soundName } from './sound-names';
import { Slot } from './sounds.api';
import { StrikeBoard, StrikePoint } from './strike-board';

/** Lets the owner drag to where each sound of one cymbal is struck, on its own picture. */
@Component({
  selector: 'cv-hit-points',
  imports: [StrikeBoard, TranslatePipe],
  template: `
    @if (points().length) {
      @if (!open()) {
        <button type="button" class="button" (click)="show()">
          {{ 'Set the hit points' | t }}
        </button>
      } @else {
        <h3>{{ 'Hit points' | t }}</h3>
        <p class="muted">
          {{
            'Drag each point to where the stick strikes. Visitors see it like this as soon as you save.'
              | t
          }}
        </p>
        <cv-strike-board
          [picture]="picture()?.address ?? null"
          [lie]="picture()?.lie ?? null"
          [points]="points()"
          (moved)="move($event)"
          (failed)="picture.set(null)"
        />
        <div class="actions">
          <button
            type="button"
            class="button primary"
            [disabled]="disabled() || !changed()"
            (click)="save.emit(wanted())"
          >
            {{ 'Save the hit points' | t }}
          </button>
          @if (placed()) {
            <button
              type="button"
              class="text-button"
              [disabled]="disabled()"
              (click)="save.emit([])"
            >
              {{ 'Back to the usual points' | t }}
            </button>
          }
          <button type="button" class="text-button" (click)="close()">{{ 'Close' | t }}</button>
        </div>
      }
    }
  `,
  styles: `
    :host {
      display: block;
      margin-top: 1rem;
    }
    .actions {
      display: flex;
      flex-wrap: wrap;
      gap: 0.75rem;
      align-items: center;
    }
  `,
})
export class HitPoints {
  private readonly shoots = inject(ShootsApi);

  readonly cymbalId = input.required<string>();
  readonly slots = input.required<Slot[]>();
  readonly disabled = input(false);
  /** Exactly as they are shown. None at all means the usual points of the type. */
  readonly save = output<{ categoryId: string; x: number; y: number }[]>();

  protected readonly open = signal(false);
  protected readonly picture = signal<CymbalAlone | null>(null);
  private readonly before = computed(() =>
    this.slots()
      .filter((slot) => slot.x !== null)
      .map((slot) => ({ id: slot.categoryId, name: soundName(slot), x: slot.x!, y: slot.y! })),
  );
  /** News about a recording must not undo what was dragged but not saved. */
  protected readonly points = linkedSignal<StrikePoint[], StrikePoint[]>({
    source: this.before,
    computation: (now, last) =>
      last && JSON.stringify(now) === JSON.stringify(last.source) ? last.value : now,
  });
  protected readonly changed = computed(
    () => JSON.stringify(this.points()) !== JSON.stringify(this.before()),
  );
  protected readonly placed = computed(() => this.slots().some((slot) => slot.placed));

  protected async show(): Promise<void> {
    this.open.set(true);
    const cymbal = this.cymbalId();
    const picture = await this.shoots.cymbalAlone(cymbal).catch(() => null);
    if (cymbal === this.cymbalId()) {
      this.picture.set(picture);
    }
  }

  protected close(): void {
    this.points.set(this.before());
    this.open.set(false);
  }

  protected move(point: StrikePoint): void {
    this.points.update((all) => all.map((each) => (each.id === point.id ? point : each)));
  }

  /** All of them: a point that was not moved would otherwise make room for one that was. */
  protected wanted() {
    return this.points().map(({ id, x, y }) => ({ categoryId: id, x, y }));
  }
}
