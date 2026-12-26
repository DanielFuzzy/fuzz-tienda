import { httpResource } from '@angular/common/http';
import {
  Component,
  afterNextRender,
  computed,
  inject,
  input,
  linkedSignal,
  output,
  viewChild,
} from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { CymbalRow, RowItem } from '../../../shared/cymbal-row/cymbal-row';
import { Disc } from '../../../shared/disc';
import { LocalNumberPipe, TranslatePipe, localNumber } from '../../../shared/i18n/i18n';
import { Assessment, CYMBAL_TYPES, GRADES } from '../../collection/collection.api';
import { Cover } from '../../media/media.api';
import { CymbalFace } from '../../studio/studio.api';
import { Drawer, describeWeight } from './drawers.api';

const RENEW_AFTER = 30_000;

/**
 * One column from close up, with its real cymbals in their real order, each with its own picture.
 * It is only for looking: nothing here changes where a cymbal is stored.
 */
@Component({
  selector: 'cv-column-explorer',
  imports: [CymbalRow, Disc, LocalNumberPipe, RouterLink, TranslatePipe],
  templateUrl: './column-explorer.html',
  styleUrl: './column-explorer.scss',
  host: { '(document:keydown.escape)': 'left.emit()' },
})
export class ColumnExplorer {
  private readonly router = inject(Router);

  readonly drawer = input.required<Drawer>();
  readonly number = input.required<number>();
  /** The cymbal to begin with. Otherwise it is the one in front. */
  readonly start = input<string | null>(null);
  readonly labelled = input<ReadonlySet<string> | null>(null);
  readonly left = output();
  /** The owner wants to do something with this cymbal. */
  readonly handled = output<string>();

  protected readonly types = CYMBAL_TYPES;
  protected readonly grades = GRADES;
  protected readonly describeWeight = describeWeight;

  private readonly row = viewChild.required(CymbalRow);
  private readonly cymbals = computed(() => this.drawer().compartments[this.number() - 1].cymbals);

  /** Stays with the cymbal when the order changes, and close to it when it was taken out. */
  protected readonly current = linkedSignal<{ ids: string[]; start: string | null }, number>({
    source: () => ({ ids: this.cymbals().map((each) => each.id), start: this.start() }),
    computation: ({ ids, start }, before) => {
      const same = before?.source.start === start;
      const known = ids.indexOf((same && before?.source.ids[before.value]) || (start ?? ''));
      return known >= 0 ? known : Math.max(0, Math.min(before?.value ?? 0, ids.length - 1));
    },
  });
  readonly cymbal = computed(() => this.cymbals().at(this.current()) ?? null);
  /** Belongs to one cymbal. The next one is seen from the front again. */
  protected readonly turned = linkedSignal<string | undefined, boolean>({
    source: () => this.cymbal()?.id,
    computation: () => false,
  });

  /** Only another set of cymbals asks for pictures again, not another order. */
  private readonly ids = computed(() =>
    this.cymbals()
      .map((each) => each.id)
      .sort()
      .slice(0, 100)
      .join(','),
  );
  private readonly faces = httpResource<CymbalFace[]>(() =>
    this.ids() ? `/api/studio/faces?cymbalIds=${this.ids()}` : undefined,
  );
  private readonly covers = httpResource<Cover[]>(() =>
    this.ids() ? `/api/media/covers?cymbalIds=${this.ids()}` : undefined,
  );
  private readonly pictures = computed(() => {
    const faces = this.faces.hasValue() ? this.faces.value() : [];
    const covers = this.covers.hasValue() ? this.covers.value() : [];
    return new Map(
      this.cymbals().map(({ id }) => {
        const face = faces.find((each) => each.cymbalId === id);
        return [
          id,
          {
            front: face?.front ?? null,
            back: face?.back ?? null,
            photo: covers.find((each) => each.cymbalId === id)?.thumbnail ?? null,
          },
        ];
      }),
    );
  });
  protected readonly loaded = computed(() => this.faces.hasValue() && this.covers.hasValue());
  protected readonly sides = computed(() => {
    const { front, back, photo } = this.pictures().get(this.cymbal()?.id ?? '') ?? {
      front: null,
      back: null,
      photo: null,
    };
    return { front, back, photo, shown: this.turned() ? back : (front ?? photo) };
  });
  protected readonly items = computed<RowItem[]>(() =>
    this.cymbals().map((each) => {
      const own = this.pictures().get(each.id);
      const turned = this.turned() && each.id === this.cymbal()?.id;
      const cutOut = turned ? own?.back : own?.front;
      return {
        id: each.id,
        name: each.displayName,
        caption: `${localNumber(each.diameterInches)}″ · ${describeWeight(each)}`,
        diameterInches: each.diameterInches,
        picture: cutOut ?? own?.photo ?? null,
        cutOut: !!cutOut,
      };
    }),
  );

  private readonly assessments = httpResource<Assessment[]>(() => {
    const cymbal = this.cymbal();
    return cymbal ? `/api/cymbals/${cymbal.id}/condition-assessments` : undefined;
  });
  protected readonly grade = computed(() =>
    this.assessments.hasValue() ? (this.assessments.value().at(0)?.grade ?? null) : null,
  );

  private renewed = 0;

  constructor() {
    afterNextRender(() => this.row().focus());
  }

  /** Shows a cymbal that was picked elsewhere. */
  show(cymbalId: string): void {
    this.row().go(this.cymbals().findIndex((each) => each.id === cymbalId));
  }

  protected open(cymbalId: string): void {
    void this.router.navigate(['/cymbals', cymbalId]);
  }

  /** The links end after some minutes. A picture that is really broken must not cause a loop. */
  protected renewLinks(): void {
    if (Date.now() - this.renewed > RENEW_AFTER) {
      this.renewed = Date.now();
      this.faces.reload();
      this.covers.reload();
    }
  }
}
