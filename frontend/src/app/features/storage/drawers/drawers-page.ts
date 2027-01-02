import { httpResource } from '@angular/common/http';
import {
  Component,
  Injector,
  afterNextRender,
  computed,
  effect,
  inject,
  input,
  linkedSignal,
  signal,
  viewChild,
  viewChildren,
} from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { describeError } from '../../../core/api/problem';
import { LocalDatePipe, TranslatePipe, t } from '../../../shared/i18n/i18n';
import { Page } from '../../collection/collection.api';
import { OpenBatch } from '../../ingestion/batch.api';
import { DraftOverview } from '../../ingestion/ingestion.api';
import { ScanButton } from '../../ingestion/scan-button';
import { QrLabel } from '../../qr/qr.api';
import { QrLookup } from '../../qr/qr-lookup';
import { StorageUnit } from '../storage.api';
import { closeUpOf } from '../../../shared/flight-case/case-geometry';
import { ColumnExplorer } from './column-explorer';
import { ColumnPanel } from './column-panel';
import { OpenPlan } from '../plans/plans.api';
import { DrawerCard } from './drawer-card';
import {
  BALANCES,
  Drawer,
  DrawerSettings,
  Drawers,
  DrawersApi,
  Rebalance,
  Spot,
  TakenOut,
  describeIndex,
  describeLoad,
  kilograms,
} from './drawers.api';
import { FlightCase } from './flight-case';
import { DrawerForm } from './limits-form';
import { Todo } from '../../todo/todo';

/** The home page: the two flight cases with their real contents, and the ways to scan. */
@Component({
  selector: 'cv-drawers-page',
  imports: [
    ColumnExplorer,
    ColumnPanel,
    DrawerCard,
    DrawerForm,
    FlightCase,
    LocalDatePipe,
    QrLookup,
    RouterLink,
    ScanButton,
    TranslatePipe,
  ],
  templateUrl: './drawers-page.html',
  styleUrls: ['../../../shared/flight-case/stage.scss', './drawers-page.scss'],
})
export class DrawersPage {
  private readonly api = inject(DrawersApi);
  protected readonly todo = inject(Todo);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly injector = inject(Injector);

  /** Query parameters, so that other pages can point to a column. */
  readonly drawer = input<string>();
  readonly column = input<string>();
  /** Set while looking into the column, so that the browser's back button leads out of it. */
  readonly look = input<string>();
  /** The cymbal to begin with. */
  readonly cymbal = input<string>();

  protected readonly describeError = describeError;
  protected readonly describeIndex = describeIndex;
  protected readonly describeLoad = describeLoad;
  protected readonly kilograms = kilograms;
  protected readonly balances = BALANCES;
  protected readonly closeUpOf = closeUpOf;

  protected readonly state = httpResource<Drawers>(() => '/api/storage/drawers');
  protected readonly rebalance = httpResource<Rebalance | null>(
    () => '/api/storage/drawers/rebalance',
  );
  private readonly labels = httpResource<Page<QrLabel>>(
    () => '/api/qr-labels?status=ASSIGNED&size=100',
  );
  protected readonly otherUnits = httpResource<StorageUnit[]>(() => '/api/storage/units');
  /** Not part of the drawers until each cymbal is confirmed. */
  private readonly plans = httpResource<OpenPlan[]>(() => '/api/storage/plans');
  private readonly scans = httpResource<OpenBatch[]>(() => '/api/batches');
  private readonly drafts = httpResource<DraftOverview>(() => '/api/ingestions');
  protected readonly unfinished = computed(() => {
    const scans = this.scans.hasValue() ? this.scans.value() : [];
    const drafts = this.drafts.hasValue() ? this.drafts.value().drafts : [];
    const links = [
      ...scans.map((scan) => ['/scan', scan.id]),
      ...drafts.map((draft) => ['/register', draft.id]),
    ];
    return links.length
      ? { count: links.length, link: links.length === 1 ? links[0] : ['/scan'] }
      : null;
  });
  protected readonly waiting = computed(() => {
    const plans = this.plans.hasValue() ? this.plans.value() : [];
    return plans.length
      ? {
          count: plans.reduce((sum, plan) => sum + plan.waiting, 0),
          link: plans.length === 1 ? ['/storage/plans', plans[0].id] : ['/scan'],
        }
      : null;
  });
  protected readonly anything = computed(
    () =>
      !!this.unfinished() ||
      !!this.waiting() ||
      this.todo.toShip() +
        this.todo.toLookAt() +
        this.todo.toAnswer() +
        this.todo.toApprove() +
        this.todo.toImport() >
        0,
  );
  /** Whether the camera is looking for a label. */
  protected readonly reading = signal(false);
  /** Null unless all labels are known, because a missing one would be reported as none. */
  protected readonly labelled = computed(() => {
    const page = this.labels.hasValue() ? this.labels.value() : null;
    return page && page.items.length === page.total
      ? new Set(page.items.map((label) => label.cymbal?.id ?? ''))
      : null;
  });

  protected readonly selected = linkedSignal<Spot>(() => {
    const drawer = Number(this.drawer());
    const column = Number(this.column());
    return {
      drawer: drawer === 2 ? 2 : 1,
      column: column >= 1 && column <= 8 ? column : 1,
    };
  });
  protected readonly inside = linkedSignal(() => !!this.look());
  protected readonly start = linkedSignal(() => this.cymbal() ?? null);
  /** The cymbal whose actions are open beside the picture. */
  protected readonly handled = signal<string | null>(null);
  private readonly explorer = viewChild(ColumnExplorer);
  private readonly cases = viewChildren(FlightCase);
  protected readonly seen = computed(() => this.explorer()?.cymbal()?.id ?? null);
  protected readonly open = signal<ReadonlySet<number>>(new Set([1, 2]));
  protected readonly editing = signal<number | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  /** Kept while a fresh answer is on its way, so that the picture doesn't flicker. */
  protected readonly shown = linkedSignal<Drawers | undefined, Drawers | undefined>({
    source: () => (this.state.hasValue() ? this.state.value() : undefined),
    computation: (now, before) => now ?? before?.value,
  });
  protected readonly selectedDrawer = computed(() =>
    this.shown()?.drawers.find((each) => each.number === this.selected().drawer),
  );
  protected readonly balance = computed(() => {
    const drawers = this.shown()?.drawers.filter((each) => each.balance.state !== 'EMPTY') ?? [];
    if (!drawers.length) {
      return { balanced: false, text: t('Nothing to compare') };
    }
    const uneven = drawers.filter((each) => each.balance.state !== 'BALANCED');
    return {
      balanced: !uneven.length,
      text: uneven.length
        ? uneven.map((each) => `${each.number}: ${t(BALANCES[each.balance.state])}`).join('. ')
        : t('Balanced'),
    };
  });

  constructor() {
    effect(() => {
      const drawer = this.selected().drawer;
      this.open.update((open) => new Set([...open, drawer]));
    });
  }

  protected enter(drawer: number, column: number, cymbal: string | null = null): void {
    this.selected.set({ drawer, column });
    this.start.set(cymbal);
    this.inside.set(true);
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { drawer, column, look: 1, cymbal },
      scroll: 'manual',
    });
  }

  protected enterAt(drawer: Drawer, cymbal: string): void {
    const explorer = this.explorer();
    if (explorer) {
      explorer.show(cymbal);
      return;
    }
    const column = drawer.compartments.find((each) => each.cymbals.some((c) => c.id === cymbal));
    if (column) {
      this.enter(drawer.number, column.number, cymbal);
    }
  }

  protected leave(): void {
    if (!this.inside()) {
      return;
    }
    const { drawer, column } = this.selected();
    this.inside.set(false);
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { drawer, column },
      replaceUrl: true,
      scroll: 'manual',
    });
    afterNextRender(
      () =>
        this.cases()
          .find((each) => each.drawer().number === drawer)
          ?.focus(column),
      { injector: this.injector },
    );
  }

  /** The actions stay where they were: beside the picture, or below it on a small screen. */
  protected handle(cymbal: string): void {
    this.handled.set(cymbal);
    afterNextRender(
      () =>
        document.querySelector('cv-column-panel li.active')?.scrollIntoView({ block: 'nearest' }),
      { injector: this.injector },
    );
  }

  protected toggle(drawer: number): void {
    this.open.update((open) => {
      const next = new Set(open);
      if (!next.delete(drawer)) {
        next.add(drawer);
      }
      return next;
    });
  }

  protected share(drawer: Drawer): number {
    return Math.round((drawer.load.measuredGrams / drawer.limitGrams) * 100);
  }

  protected reload(): void {
    this.state.reload();
    this.rebalance.reload();
  }

  protected async putBack(out: TakenOut): Promise<void> {
    if (await this.run(() => this.api.confirmReturned(out.cymbal.id, out.drawerVersion))) {
      this.selected.set({ drawer: out.drawerNumber, column: out.compartment });
    }
  }

  protected async change(drawer: Drawer, settings: DrawerSettings): Promise<void> {
    if (await this.run(() => this.api.change(drawer, settings))) {
      this.editing.set(null);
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
      return false;
    } finally {
      // Also after a failure: the picture may be outdated.
      this.reload();
      this.busy.set(false);
    }
  }
}
