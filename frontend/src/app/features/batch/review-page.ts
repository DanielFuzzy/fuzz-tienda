import { httpResource } from '@angular/common/http';
import {
  Component,
  computed,
  effect,
  inject,
  input,
  linkedSignal,
  signal,
  untracked,
} from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { FromServerPipe, LocalNumberPipe, TranslatePipe, t } from '../../shared/i18n/i18n';
import { CYMBAL_TYPES } from '../collection/collection.api';
import {
  Batch,
  BatchApi,
  BatchDraft,
  IntakeCover,
  isChecked,
  isDiscarded,
  isRegistered,
  needsChecking,
} from '../ingestion/batch.api';
import { Spot, describeIndex } from '../storage/drawers/drawers.api';
import { PlanDrawers } from '../storage/plans/plan-drawers';
import {
  Plan,
  PlannedCymbal,
  PlansApi,
  describePlace,
  describePosition,
} from '../storage/plans/plans.api';

const COLUMNS = [1, 2, 3, 4, 5, 6, 7, 8];

/** The last look at all cymbals of a batch and at their places, before they are registered. */
@Component({
  selector: 'cv-review-page',
  imports: [FromServerPipe, LocalNumberPipe, PlanDrawers, RouterLink, TranslatePipe],
  templateUrl: './review-page.html',
  styleUrl: './review-page.scss',
})
export class ReviewPage {
  private readonly api = inject(BatchApi);
  private readonly plans = inject(PlansApi);
  private readonly router = inject(Router);

  readonly id = input.required<string>();

  protected readonly describeError = describeError;
  protected readonly describeIndex = describeIndex;
  protected readonly describePlace = describePlace;
  protected readonly describePosition = describePosition;
  protected readonly types = CYMBAL_TYPES;
  protected readonly columns = COLUMNS;
  protected readonly isChecked = isChecked;
  protected readonly isRegistered = isRegistered;

  protected readonly batch = httpResource<Batch>(() => `/api/batches/${this.id()}`);
  /** Something has to be checked before there can be a plan. */
  private readonly planned = computed(
    () =>
      this.batch.hasValue() &&
      this.batch
        .value()
        .drafts.some((each) => !isDiscarded(each) && each.sheet && !each.sheet.onItsWay),
  );
  protected readonly plan = httpResource<Plan>(() =>
    this.planned() ? `/api/storage/plans/${this.id()}` : undefined,
  );

  /** Both are kept while fresh answers are on their way, so that the page doesn't jump. */
  protected readonly shown = linkedSignal<Batch | undefined, Batch | undefined>({
    source: () => (this.batch.hasValue() ? this.batch.value() : undefined),
    computation: (now, before) => now ?? before?.value,
  });
  protected readonly shownPlan = linkedSignal<Plan | undefined, Plan | undefined>({
    source: () => (this.plan.hasValue() ? this.plan.value() : undefined),
    computation: (now, before) => now ?? before?.value,
  });

  protected readonly cards = computed(() => {
    const places = new Map(this.shownPlan()?.cymbals.map((each) => [each.key, each]));
    return (this.shown()?.drafts ?? [])
      .filter((each) => !isDiscarded(each))
      .map((draft, index) => ({ draft, number: index + 1, planned: places.get(draft.id) ?? null }));
  });
  protected readonly ready = computed(() =>
    this.cards()
      .map((each) => each.draft)
      .filter(isChecked),
  );
  protected readonly unchecked = computed(
    () => this.cards().filter((each) => needsChecking(each.draft)).length,
  );
  protected readonly registered = computed(
    () => this.cards().filter((each) => isRegistered(each.draft)).length,
  );

  private readonly ids = computed(() =>
    this.cards()
      .map((each) => each.draft.id)
      .join(','),
  );
  private readonly covers = httpResource<IntakeCover[]>(() =>
    this.ids() ? `/api/ingestions/covers?ids=${this.ids()}` : undefined,
  );
  protected readonly photos = computed(
    () =>
      new Map(
        (this.covers.hasValue() ? this.covers.value() : []).map((each) => [
          each.intakeId,
          each.thumbnail,
        ]),
      ),
  );

  protected readonly looking = signal<string | null>(null);
  /** The cymbal that gets the next column the owner chooses. */
  protected readonly changing = signal<string | null>(null);
  protected readonly problems = signal<ReadonlyMap<string, string>>(new Map());
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  constructor() {
    // Nothing is decided yet, so the plan may follow what has changed in the drawers meanwhile.
    let tried = false;
    effect(() => {
      const plan = this.plan.hasValue() ? this.plan.value() : null;
      const untouched = plan?.status === 'READY' || plan?.status === 'DRAFT';
      if (plan?.outdated && untouched && !untracked(this.registered) && !tried) {
        tried = true;
        void untracked(() => this.recalculate());
      }
    });
  }

  protected weightOf(sheet: { weightGrams: number | null; weightMeasured: boolean }) {
    if (sheet.weightGrams === null) {
      return { kind: 'unknown', label: t('Weight unknown') };
    }
    return sheet.weightMeasured
      ? { kind: 'measured', label: t('Weighed') }
      : { kind: 'estimated', label: t('Estimated weight') };
  }

  protected look(key: string): void {
    this.looking.set(key);
  }

  protected startChanging(key: string): void {
    this.looking.set(key);
    this.changing.set(this.changing() === key ? null : key);
  }

  /** A column of the picture was chosen. It only matters while a place is being changed. */
  protected chooseSpot({ drawer, column }: Spot): void {
    const key = this.changing();
    if (key) {
      void this.choose(key, drawer, column);
    }
  }

  protected choose(key: string, drawer: number, column: number, index?: number): Promise<void> {
    const target = this.shownPlan()!.drawers.find((each) => each.number === drawer)!;
    return this.run(() => this.plans.choose(this.id(), key, target.drawerId, column, index));
  }

  /** The value is a drawer and a column, such as "2-5". */
  protected chooseNamed(key: string, value: string): Promise<void> {
    const [drawer, column] = value.split('-').map(Number);
    return this.choose(key, drawer, column);
  }

  protected indexes({ place }: PlannedCymbal): number[] {
    return Array.from({ length: (place?.companions ?? 0) + 1 }, (_, index) => index);
  }

  protected release(key: string): Promise<void> {
    this.changing.set(null);
    return this.run(() => this.plans.release(this.id(), key));
  }

  protected recalculate(): Promise<void> {
    return this.run(() => this.plans.recalculate(this.id()));
  }

  protected register(drafts: BatchDraft[]): Promise<void> {
    return this.run(async () => {
      this.changing.set(null);
      const results = await this.api.register(
        this.id(),
        drafts.map((each) => each.id),
      );
      this.problems.set(
        new Map(results.flatMap((each) => (each.problem ? [[each.draftId, each.problem]] : []))),
      );
      if (!this.problems().size && !this.unchecked()) {
        await this.router.navigate(
          this.shownPlan()?.cymbals.length ? ['/storage/plans', this.id()] : ['/collection'],
        );
      }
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
      this.batch.reload();
      this.plan.reload();
    }
  }
}
