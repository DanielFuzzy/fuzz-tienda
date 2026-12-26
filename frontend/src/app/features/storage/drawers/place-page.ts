import { httpResource } from '@angular/common/http';
import { Component, computed, inject, input, linkedSignal, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../../core/api/problem';
import { FromServerPipe, LocalNumberPipe, TranslatePipe } from '../../../shared/i18n/i18n';
import { CymbalLabel } from '../../qr/cymbal-label';
import { DrawerCard } from './drawer-card';
import {
  Drawer,
  DrawerAdvice,
  Drawers,
  DrawersApi,
  PlaceOption,
  Spot,
  describeIndex,
  describeLoad,
  describeWeight,
  sameSpot,
} from './drawers.api';
import { FlightCase, PreviewCymbal } from './flight-case';

const ALTERNATIVES = 3;

const spotOf = (option: PlaceOption): Spot => ({
  drawer: option.drawerNumber,
  column: option.compartment,
});

/**
 * Finds a place for one cymbal, right after it was registered or later. Everything is a proposal
 * until the owner says that the cymbal really stands there.
 */
@Component({
  selector: 'cv-place-page',
  imports: [
    CymbalLabel,
    DrawerCard,
    FlightCase,
    FromServerPipe,
    LocalNumberPipe,
    RouterLink,
    TranslatePipe,
  ],
  templateUrl: './place-page.html',
  styleUrl: './place-page.scss',
})
export class PlacePage {
  private readonly api = inject(DrawersApi);

  readonly id = input.required<string>();
  /** Query parameter: the cymbal was registered a moment ago. */
  readonly registered = input<string>();

  protected readonly describeError = describeError;
  protected readonly describeIndex = describeIndex;
  protected readonly describeLoad = describeLoad;
  protected readonly describeWeight = describeWeight;
  protected readonly spotOf = spotOf;
  protected readonly sameSpot = sameSpot;

  protected readonly advice = httpResource<DrawerAdvice>(
    () => `/api/cymbals/${this.id()}/drawer/recommendation`,
  );
  protected readonly state = httpResource<Drawers>(() => '/api/storage/drawers');

  protected readonly known = computed(() => (this.advice.hasValue() ? this.advice.value() : null));
  protected readonly best = computed(() => this.known()?.options[0] ?? null);
  /** The column the owner is looking at. It starts at the recommendation. */
  protected readonly chosen = linkedSignal<Spot | null>(() => {
    const best = this.best();
    return best && spotOf(best);
  });
  protected readonly option = computed(
    () => this.known()?.options.find((each) => sameSpot(spotOf(each), this.chosen())) ?? null,
  );
  protected readonly rejection = computed(
    () =>
      this.known()?.rejections.find((each) =>
        sameSpot({ drawer: each.drawerNumber, column: each.compartment }, this.chosen()),
      ) ?? null,
  );
  protected readonly alternatives = computed(() =>
    (this.known()?.options ?? []).slice(0, ALTERNATIVES + 1),
  );
  protected readonly frontToBack = linkedSignal(() => this.option()?.frontToBack ?? 0);

  /** The cymbals of the chosen column without this one, from front to back. */
  protected readonly others = computed(() => {
    const spot = this.chosen();
    if (!spot || !this.state.hasValue()) {
      return [];
    }
    return this.state
      .value()
      .drawers[spot.drawer - 1].compartments[spot.column - 1].cymbals.filter(
        (each) => each.id !== this.id(),
      );
  });
  protected readonly indexes = computed(() =>
    Array.from({ length: this.others().length + 1 }, (_, index) => index),
  );
  protected readonly inFront = computed(() => this.others().slice(0, this.frontToBack()));

  private readonly standsAt = computed(() => {
    for (const drawer of this.state.hasValue() ? this.state.value().drawers : []) {
      for (const column of drawer.compartments) {
        const index = column.cymbals.findIndex((each) => each.id === this.id());
        if (index >= 0) {
          return { drawer: drawer.number, column: column.number, index };
        }
      }
    }
    return null;
  });
  protected readonly alreadyThere = computed(
    () => sameSpot(this.standsAt(), this.chosen()) && this.standsAt()?.index === this.frontToBack(),
  );

  protected readonly weighing = signal(true);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly stored = signal<Spot | null>(null);

  protected readonly closed = signal<readonly number[]>([]);

  protected toggle(drawer: number): void {
    this.closed.update((closed) =>
      closed.includes(drawer) ? closed.filter((each) => each !== drawer) : [...closed, drawer],
    );
  }

  protected choose(drawer: number, column: number): void {
    this.chosen.set({ drawer, column });
  }

  protected columnIn(drawer: Drawer, spot: Spot | null): number | null {
    return spot?.drawer === drawer.number ? spot.column : null;
  }

  protected previewIn(drawer: Drawer): PreviewCymbal | null {
    const option = this.option();
    if (!option) {
      return null;
    }
    return {
      id: this.id(),
      diameterInches: this.known()!.cymbal.diameterInches,
      // Not in this drawer, but it must vanish from where it stands now.
      column: option.drawerNumber === drawer.number ? option.compartment : 0,
      frontToBack: this.frontToBack(),
    };
  }

  protected async weigh(grams: number, source: string): Promise<void> {
    if (!Number.isInteger(grams) || grams < 1 || grams > 100_000) {
      this.weightInvalid.set(true);
      return;
    }
    this.weightInvalid.set(false);
    if (await this.run(() => this.api.weigh(this.id(), grams, source))) {
      this.advice.reload();
    }
  }
  protected readonly weightInvalid = signal(false);

  protected async confirm(option: PlaceOption, reason: string): Promise<void> {
    const done = await this.run(() =>
      this.api.confirmPlaced(
        this.id(),
        { ...option, frontToBack: this.frontToBack() },
        reason || null,
      ),
    );
    if (done) {
      this.stored.set(spotOf(option));
      this.state.reload();
    }
  }

  private async run(action: () => Promise<unknown>): Promise<boolean> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await action();
      return true;
    } catch (error) {
      this.error.set(describeError(error));
      // The drawers may have changed, so the old advice must not be confirmed.
      this.advice.reload();
      this.state.reload();
      return false;
    } finally {
      this.busy.set(false);
    }
  }
}
