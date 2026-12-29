import { httpResource } from '@angular/common/http';
import { Component, computed, inject, input, linkedSignal, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { describeError } from '../../../core/api/problem';
import { FromServerPipe, LocalNumberPipe, TranslatePipe } from '../../../shared/i18n/i18n';
import { describeIndex, describeWeight } from '../drawers/drawers.api';
import { PlanDrawers } from './plan-drawers';
import { Plan, PlannedCymbal, PlansApi, describePlace, describePosition } from './plans.api';

/** Leads the owner through putting registered cymbals away. Only what they confirm is stored. */
@Component({
  selector: 'cv-checklist-page',
  imports: [FromServerPipe, LocalNumberPipe, PlanDrawers, RouterLink, TranslatePipe],
  templateUrl: './checklist-page.html',
  styleUrl: './checklist-page.scss',
})
export class ChecklistPage {
  private readonly api = inject(PlansApi);
  private readonly router = inject(Router);

  readonly id = input.required<string>();

  protected readonly describeError = describeError;
  protected readonly describeIndex = describeIndex;
  protected readonly describePlace = describePlace;
  protected readonly describePosition = describePosition;
  protected readonly describeWeight = describeWeight;

  protected readonly plan = httpResource<Plan>(() => `/api/storage/plans/${this.id()}`);
  /** Kept while a fresh answer is on its way, so that the page doesn't jump. */
  protected readonly shown = linkedSignal<Plan | undefined, Plan | undefined>({
    source: () => (this.plan.hasValue() ? this.plan.value() : undefined),
    computation: (now, before) => now ?? before?.value,
  });
  private readonly registered = computed(() =>
    (this.shown()?.cymbals ?? []).filter((each) => each.cymbalId),
  );
  protected readonly placed = computed(() => this.registered().filter((each) => each.placedAt));
  /** Column by column, the ones at the back first, because the others go in front of them. */
  protected readonly waiting = computed(() =>
    this.registered()
      .filter((each) => !each.placedAt)
      .sort(
        (a, b) =>
          Number(!a.place) - Number(!b.place) ||
          (a.place?.drawerNumber ?? 0) - (b.place?.drawerNumber ?? 0) ||
          (a.place?.compartment ?? 0) - (b.place?.compartment ?? 0) ||
          (b.place?.frontToBack ?? 0) - (a.place?.frontToBack ?? 0),
      ),
  );
  protected readonly placeable = computed(() => this.waiting().filter((each) => each.place));
  protected readonly cancelled = computed(() => this.shown()?.status === 'CANCELLED');

  protected readonly ticked = signal<ReadonlySet<string>>(new Set());
  protected readonly selected = computed(() =>
    this.placeable().filter((each) => this.ticked().has(each.key)),
  );
  protected readonly looking = signal<string | null>(null);
  protected readonly problems = signal<ReadonlyMap<string, string>>(new Map());
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly leaving = signal(false);

  protected tick(key: string, on: boolean): void {
    this.ticked.update((all) => {
      const next = new Set(all);
      if (on) {
        next.add(key);
      } else {
        next.delete(key);
      }
      return next;
    });
  }

  /** Whether the order still differs from the final one, because others are missing. */
  protected differsNow({ place }: PlannedCymbal): boolean {
    return !!place && place.companions !== place.standingNow;
  }

  protected confirm(cymbals: PlannedCymbal[]): Promise<void> {
    return this.run(async () => {
      const results = await this.api.confirmPlaced(
        this.id(),
        cymbals.map((each) => each.key),
      );
      this.problems.set(
        new Map(results.flatMap((each) => (each.problem ? [[each.key, each.problem]] : []))),
      );
      this.ticked.set(new Set());
    });
  }

  protected recalculate(): Promise<void> {
    return this.run(() => this.api.recalculate(this.id()));
  }

  protected cancel(): Promise<void> {
    return this.run(async () => {
      await this.api.cancel(this.id());
      await this.router.navigate(['/storage']);
    });
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await action();
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
      this.plan.reload();
    }
  }
}
