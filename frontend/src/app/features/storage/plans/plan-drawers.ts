import { httpResource } from '@angular/common/http';
import { Component, computed, effect, input, linkedSignal, output, untracked } from '@angular/core';
import { describeError } from '../../../core/api/problem';
import { TranslatePipe, t } from '../../../shared/i18n/i18n';
import {
  Drawer,
  Drawers,
  LOAD_LEVELS,
  Spot,
  describeLoad,
  describeWeight,
  kilograms,
} from '../drawers/drawers.api';
import { FlightCase, ProposedCymbal } from '../drawers/flight-case';
import { Plan, ProjectedDrawer } from './plans.api';

/**
 * Both drawers as they would be. What stands there is drawn plainly, and what is only proposed has
 * a dashed outline. The load is shown the same way, with the proposal apart.
 */
@Component({
  selector: 'cv-plan-drawers',
  imports: [FlightCase, TranslatePipe],
  template: `
    @if (state.error(); as problem) {
      <p class="notice error" role="alert">{{ describeError(problem) }}</p>
    }
    <p class="legend muted">
      <span class="key standing"></span>{{ 'Stands there now' | t }}
      <span class="key proposed"></span>{{ 'Proposed' | t }} <span class="key unknown">?</span
      >{{ 'Weight unknown' | t }}
    </p>
    @for (each of drawers(); track each.drawer.id) {
      <section [attr.aria-labelledby]="'plan-drawer-' + each.drawer.number">
        <div class="head">
          <h2 [id]="'plan-drawer-' + each.drawer.number">
            {{ 'Drawer {0}' | t: each.drawer.number }}
          </h2>
          <div class="load">
            <p>
              <strong>{{ kilograms(each.load.confirmed.measuredGrams) }}</strong>
              @if (each.load.projected.cymbals !== each.load.confirmed.cymbals) {
                → <strong>{{ total(each.load) }}</strong>
              }
              / {{ kilograms(each.load.limitGrams) }}
            </p>
            <div class="bar" aria-hidden="true">
              <div class="now" [style.width.%]="each.now"></div>
              <div class="then" [style.width.%]="each.then"></div>
            </div>
            <p class="muted">{{ describe(each.load) }}</p>
          </div>
        </div>
        <cv-flight-case
          [drawer]="each.drawer"
          [proposed]="each.proposed"
          [highlighted]="highlighted()"
          [marksUnknown]="true"
          [selected]="spot()?.drawer === each.drawer.number ? spot()!.column : null"
          (columnChosen)="look(each.drawer.number, $event)"
          (cymbalChosen)="lookAt(each, $event)"
        />
        @if (spot()?.drawer === each.drawer.number) {
          <div class="column" role="status">
            <h3>{{ 'Drawer {0}, C{1}' | t: each.drawer.number : spot()!.column }}</h3>
            @if (inside().length) {
              <p class="muted">{{ 'From front to back:' | t }}</p>
              <ol>
                @for (cymbal of inside(); track cymbal.id) {
                  <li [class.new]="cymbal.proposed">
                    {{ cymbal.name }}
                    <span class="muted">
                      {{ cymbal.weight }} ·
                      {{ cymbal.proposed ? ('Proposed' | t) : ('Stands there now' | t) }}
                    </span>
                  </li>
                }
              </ol>
            } @else {
              <p class="muted">{{ 'This column is empty.' | t }}</p>
            }
          </div>
        }
      </section>
    }
  `,
  styles: `
    :host {
      display: grid;
      gap: 0.75rem;
    }
    section {
      padding: 0.75rem 1rem 1rem;
      border: 1px solid var(--line);
      border-radius: 12px;
      background: var(--surface);
    }
    .head {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: 0.25rem 1.5rem;
      margin-bottom: 0.5rem;
    }
    .load {
      flex: 0 1 22rem;
      font-size: 0.875rem;
    }
    p {
      margin: 0;
    }
    .notice {
      margin: 0;
    }
    .bar {
      display: flex;
      height: 0.6rem;
      margin: 0.25rem 0 0.35rem;
      overflow: hidden;
      border-radius: 99px;
      background: var(--raised);
    }
    .now {
      background: var(--ink-muted);
    }
    .then {
      background: repeating-linear-gradient(
        -45deg,
        var(--violet-bright) 0 4px,
        var(--violet-wash) 4px 7px
      );
    }
    .legend {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 0.35rem 0.5rem;
      font-size: 0.875rem;
    }
    .key {
      width: 1.1rem;
      height: 1.1rem;
      border-radius: 50%;
      line-height: 1rem;
      text-align: center;
    }
    .key + .key,
    .key:not(:first-child) {
      margin-left: 0.75rem;
    }
    .standing {
      background: var(--bronze);
    }
    .proposed {
      border: 2px dashed #cdbdff;
    }
    .unknown {
      border: 1px solid var(--warn);
      color: var(--warn);
      font-size: 0.8125rem;
      font-weight: 750;
    }
    .column {
      margin-top: 0.75rem;
      padding-top: 0.75rem;
      border-top: 1px solid var(--line);
    }
    ol {
      margin: 0.35rem 0 0;
      padding-left: 1.4rem;
    }
    .new::marker {
      color: var(--violet-bright);
      font-weight: 750;
    }
  `,
})
export class PlanDrawers {
  readonly plan = input.required<Plan>();
  /** The cymbal the owner is looking at. */
  readonly highlighted = input<string | null>(null);
  readonly columnChosen = output<Spot>();
  readonly cymbalChosen = output<string>();

  protected readonly describeError = describeError;
  protected readonly kilograms = kilograms;
  protected readonly state = httpResource<Drawers>(() => '/api/storage/drawers');

  private readonly shown = linkedSignal<Drawer[] | undefined, Drawer[]>({
    source: () => (this.state.hasValue() ? this.state.value().drawers : undefined),
    computation: (now, before) => now ?? before?.value ?? [],
  });
  protected readonly drawers = computed(() =>
    this.shown().map((drawer) => {
      const load = this.plan().drawers.find((each) => each.drawerId === drawer.id)!;
      const share = (grams: number) => Math.min((grams / load.limitGrams) * 100, 100);
      const now = share(load.confirmed.measuredGrams);
      return {
        drawer,
        load,
        now,
        then: Math.max(share(load.projected.measuredGrams) - now, 0),
        proposed: this.proposedIn(drawer),
      };
    }),
  );
  /** It follows the cymbal the owner is looking at, until they look somewhere else. */
  protected readonly spot = linkedSignal<Spot | null>(() => {
    const place = this.plan().cymbals.find((each) => each.key === this.highlighted())?.place;
    return place ? { drawer: place.drawerNumber, column: place.compartment } : null;
  });
  protected readonly inside = computed(() => {
    const spot = this.spot();
    const here = this.drawers().find((each) => each.drawer.number === spot?.drawer);
    if (!spot || !here) {
      return [];
    }
    const all = here.drawer.compartments[spot.column - 1].cymbals.map((each) => ({
      id: each.id,
      name: each.displayName,
      weight: describeWeight(each),
      proposed: false,
    }));
    for (const { key, name, place, placedAt, ...facts } of [...this.plan().cymbals].sort(
      (a, b) => (a.place?.frontToBack ?? 0) - (b.place?.frontToBack ?? 0),
    )) {
      if (
        !placedAt &&
        place?.drawerNumber === spot.drawer &&
        place.compartment === spot.column &&
        place.frontToBack !== null
      ) {
        const weight = describeWeight(facts);
        all.splice(place.frontToBack, 0, { id: key, name, weight, proposed: true });
      }
    }
    return all;
  });

  constructor() {
    // A cymbal that was put away is part of the drawers from then on.
    const placed = computed(() => this.plan().cymbals.filter((each) => each.placedAt).length);
    let before: number | null = null;
    effect(() => {
      const now = placed();
      if (before !== null && now !== before) {
        untracked(() => this.state.reload());
      }
      before = now;
    });
  }

  private proposedIn(drawer: Drawer): ProposedCymbal[] {
    const standing = new Set(
      drawer.compartments.flatMap((column) => column.cymbals.map((each) => each.id)),
    );
    return this.plan().cymbals.flatMap((each) =>
      each.place?.drawerId === drawer.id &&
      each.place.frontToBack !== null &&
      !each.placedAt &&
      !standing.has(each.cymbalId ?? '')
        ? [
            {
              id: each.key,
              diameterInches: each.diameterInches,
              displayName: each.name,
              weightKnown: each.weightGrams !== null,
              column: each.place.compartment,
              frontToBack: each.place.frontToBack,
            },
          ]
        : [],
    );
  }

  /** Estimated and unknown weights come on top of what was measured. */
  protected total({ projected }: ProjectedDrawer): string {
    const measured = kilograms(projected.measuredGrams);
    return isComplete(projected) ? measured : t('at least {0}', measured);
  }

  protected describe({ projected, limitVerified, projectedLevel }: ProjectedDrawer): string {
    const parts = [t('With the proposal: {0}', describeLoad(projected))];
    // A low load would be a promise that nobody can make while weights are missing.
    if (isComplete(projected) || projectedLevel === 'MEDIUM' || projectedLevel === 'HIGH') {
      parts.push(t('load: {0}', LOAD_LEVELS[projectedLevel]));
    }
    if (!limitVerified) {
      parts.push(t('approximate limit, not verified'));
    }
    return `${parts.join(', ')}.`;
  }

  protected look(drawer: number, column: number): void {
    this.spot.set({ drawer, column });
    this.columnChosen.emit({ drawer, column });
  }

  /** Those that stand there lead to their column, proposed ones to themselves as well. */
  protected lookAt(
    { drawer, proposed }: { drawer: Drawer; proposed: ProposedCymbal[] },
    id: string,
  ) {
    const planned = proposed.find((each) => each.id === id);
    const column =
      planned?.column ??
      drawer.compartments.find((each) => each.cymbals.some((cymbal) => cymbal.id === id))!.number;
    this.look(drawer.number, column);
    if (planned) {
      this.cymbalChosen.emit(id);
    }
  }
}

/** Whether every cymbal was weighed. */
const isComplete = (load: ProjectedDrawer['projected']): boolean =>
  load.cymbals === load.withMeasuredWeight;
