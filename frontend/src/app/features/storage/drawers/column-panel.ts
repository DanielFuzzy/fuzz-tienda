import {
  Component,
  computed,
  effect,
  inject,
  input,
  model,
  output,
  signal,
  untracked,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../../core/api/problem';
import { Disc } from '../../../shared/disc';
import { LocalNumberPipe, TranslatePipe } from '../../../shared/i18n/i18n';
import {
  Column,
  ColumnLimits,
  Drawer,
  DrawersApi,
  LOAD_LEVELS,
  StandingCymbal,
  countCymbals,
  describeLoad,
  describeWeight,
  kilograms,
} from './drawers.api';
import { ColumnForm } from './limits-form';

const FEW = 4;

/** What stands in the chosen column, from front to back, and what can be done with it. */
@Component({
  selector: 'cv-column-panel',
  imports: [ColumnForm, Disc, LocalNumberPipe, RouterLink, TranslatePipe],
  templateUrl: './column-panel.html',
  styleUrl: './column-panel.scss',
})
export class ColumnPanel {
  private readonly api = inject(DrawersApi);

  readonly drawer = input.required<Drawer>();
  readonly number = input.required<number>();
  /** Cymbals that carry a QR label, or null while that is not known. */
  readonly labelled = input<ReadonlySet<string> | null>(null);
  /** Something was recorded or refused, so the picture may be outdated. */
  readonly changed = output();

  protected readonly column = computed<Column>(() => this.drawer().compartments[this.number() - 1]);
  protected readonly levels = LOAD_LEVELS;
  protected readonly kilograms = kilograms;
  protected readonly countCymbals = countCymbals;
  protected readonly describeLoad = describeLoad;
  protected readonly describeWeight = describeWeight;

  /** Without a limit there is no share of it, but there is one of the weight in the drawer. */
  protected readonly shareOfDrawer = computed(
    () => (100 * this.column().load.measuredGrams) / (this.drawer().load.measuredGrams || 1),
  );

  protected readonly whole = signal(false);
  protected readonly shown = computed(() =>
    this.whole() ? this.column().cymbals : this.column().cymbals.slice(0, FEW),
  );
  private readonly hidden = computed(() =>
    this.column()
      .cymbals.slice(FEW)
      .some((each) => each.id === this.active() || each.id === this.seen()),
  );
  protected readonly few = FEW;
  protected readonly editing = signal(false);
  /** The cymbal whose actions are open. */
  readonly active = model<string | null>(null);
  /** The cymbal that is being looked at in the picture. */
  readonly seen = input<string | null>(null);
  /** The number of a cymbal was pressed, to see it in the picture. */
  readonly shownInPicture = output<string>();
  /** The one that was picked, or else the one in front. */
  protected readonly toMove = computed(() => {
    const cymbals = this.column().cymbals;
    return (
      cymbals.find((each) => each.id === this.active()) ??
      cymbals.find((each) => each.id === this.seen()) ??
      cymbals.at(0) ??
      null
    );
  });
  protected readonly takingOut = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  /** Stays the same when only the contents change, so that a message is not wiped away. */
  private readonly place = computed(() => `${this.drawer().id} ${this.number()}`);

  constructor() {
    effect(() => {
      if (this.hidden()) {
        this.whole.set(true);
      }
    });
    effect(() => {
      if (!this.place()) {
        return;
      }
      untracked(() => {
        this.whole.set(false);
        this.editing.set(false);
        this.activate(null);
        this.error.set(null);
      });
    });
  }

  protected activate(id: string | null): void {
    this.active.update((before) => (before === id ? null : id));
    this.takingOut.set(false);
  }

  protected inFrontOf(cymbal: StandingCymbal): StandingCymbal[] {
    const cymbals = this.column().cymbals;
    return cymbals.slice(0, cymbals.indexOf(cymbal));
  }

  protected reorder(cymbal: StandingCymbal, frontToBack: number): Promise<void> {
    const { id, version } = this.drawer();
    return this.run(() =>
      this.api.confirmPlaced(cymbal.id, {
        drawerId: id,
        drawerVersion: version,
        compartment: this.number(),
        frontToBack,
      }),
    );
  }

  protected takeOut(cymbal: StandingCymbal, reason: string): Promise<void> {
    return this.run(() =>
      this.api.confirmTakenOut(cymbal.id, this.drawer().version, reason || null),
    );
  }

  protected limit(limits: ColumnLimits): Promise<void> {
    return this.run(async () => {
      await this.api.limit(this.drawer(), this.number(), limits);
      this.editing.set(false);
    });
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await action();
      this.takingOut.set(false);
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
      this.changed.emit();
    }
  }
}
