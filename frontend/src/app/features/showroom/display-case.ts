import {
  Component,
  ElementRef,
  Injector,
  afterNextRender,
  computed,
  inject,
  input,
  linkedSignal,
  output,
} from '@angular/core';
import {
  COLUMN_SHAPES,
  PICTURE,
  drawing,
  lying,
  standingShapes,
} from '../../shared/flight-case/case-geometry';
import { TranslatePipe, t } from '../../shared/i18n/i18n';
import { DisplayCase as Contents } from './arrangement';
import { LyingGift } from './gifts.api';
import { countOf, pictureOf } from './showroom.api';

let created = 0;

/**
 * A flight case like the owner's, set up for visitors, who open it themselves. It looks the same as
 * the private one and uses the same picture, but it doesn't know any drawer: only sizes and public
 * cymbals.
 */
@Component({
  selector: 'cv-display-case',
  imports: [TranslatePipe],
  templateUrl: './display-case.html',
  styleUrls: ['./display-case.scss', './lid.scss'],
})
export class DisplayCase {
  private readonly host: ElementRef<HTMLElement> = inject(ElementRef);
  private readonly injector = inject(Injector);

  readonly contents = input.required<Contents>();
  /** Those that fit the search. The others stay as shadows, so that everything keeps its place. */
  readonly found = input<ReadonlySet<string> | null>(null);
  /** Only those of this case. */
  readonly gifts = input<readonly LyingGift[]>([]);
  readonly name = input('');
  /** Without this it is only a picture. */
  readonly choosable = input(true);
  /** With its lid on. It opens with a movement as soon as this ends. */
  readonly closed = input(false);
  /** While somebody looks into a column, only the picture is left, which is what is zoomed. */
  readonly closeUp = input(false);
  /** Counted from 0. */
  readonly sectionChosen = output<number>();
  /** Somebody wants to open the lid. */
  readonly opened = output();

  /** A case that was never closed here needs no lid, and shows no movement. */
  protected readonly lid = linkedSignal<boolean, boolean>({
    source: this.closed,
    computation: (closed, before) => closed || !!before?.value,
  });

  /** It was open before, so the lid comes down. */
  protected readonly closing = linkedSignal<boolean, boolean>({
    source: this.closed,
    computation: (closed, before) => closed && before?.source === false,
  });

  protected readonly prefix = `display-${++created}-`;
  protected readonly picture = PICTURE;
  protected readonly countOf = countOf;

  protected readonly columns = computed(() =>
    this.contents().map((section, i) => {
      const found = this.found();
      const exhibits = section?.exhibits ?? [];
      const fitting = exhibits.filter((each) => !found || found.has(each.id));
      const shapes = standingShapes(
        i + 1,
        exhibits.map((each) => each.diameterInches),
      );
      const gifts = this.gifts().filter((each) => each.placement.column === i + 1);
      const brands = [...new Set(fitting.map((each) => each.manufacturer))];
      return {
        ...COLUMN_SHAPES[i],
        label: section?.label ?? '',
        filled: !!section,
        // Written upright and small when it names two sizes.
        long: (section?.label.length ?? 0) > 5,
        at: COLUMN_SHAPES[i].label,
        count: fitting.length,
        open: fitting.length > 0 || gifts.length > 0,
        gifts: gifts.map(({ id, picture, placement: { x, size, angle } }) => ({
          id,
          picture,
          transform: lying(i + 1, x, size, angle),
        })),
        thumbnail: fitting.map(pictureOf).find(Boolean) ?? null,
        description: [
          section
            ? `${section.label || t('Column {0}', i + 1)}, ${countOf(fitting.length)}${brands.length ? `: ${brands.join(', ')}` : ''}`
            : t('Empty'),
          ...(gifts.length ? [t('Something small lies here')] : []),
        ].join('. '),
        // The one in front is drawn last, over the others.
        cymbals: exhibits
          .map((exhibit, index) => ({
            exhibit,
            shadow: !fitting.includes(exhibit),
            ...drawing(exhibit.id, shapes[index]),
          }))
          .reverse(),
      };
    }),
  );

  /** Puts the keyboard on a section. */
  focus(section: number): void {
    this.host.nativeElement
      .querySelector<SVGElement>(`[data-section="${section}"]`)
      ?.focus({ preventScroll: true });
  }

  protected lift(): void {
    this.opened.emit();
    // The button is gone, so the keyboard goes on with what became visible.
    afterNextRender(
      () => {
        const host = this.host.nativeElement;
        host.querySelector<SVGElement>('.hit')?.focus({ preventScroll: true });
        const still = matchMedia('(prefers-reduced-motion: reduce)').matches;
        host.scrollIntoView({ block: 'nearest', behavior: still ? 'auto' : 'smooth' });
      },
      { injector: this.injector },
    );
  }

  protected choose(section: number, event?: Event): void {
    event?.preventDefault();
    this.sectionChosen.emit(section);
  }
}
