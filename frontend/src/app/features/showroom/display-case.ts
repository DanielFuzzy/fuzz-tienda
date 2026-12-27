import { Component, ElementRef, computed, inject, input, output } from '@angular/core';
import {
  COLUMN_SHAPES,
  PICTURE,
  drawing,
  lying,
  standingShapes,
} from '../../shared/flight-case/case-geometry';
import { t } from '../../shared/i18n/i18n';
import { DisplayCase as Contents } from './arrangement';
import { LyingGift } from './gifts.api';
import { countOf, nameOf, pictureOf } from './showroom.api';

let created = 0;

/**
 * An open flight case like the owner's, set up for visitors. It looks the same as the private one
 * and uses the same picture, but it doesn't know any drawer: only sizes and public cymbals.
 */
@Component({
  selector: 'cv-display-case',
  templateUrl: './display-case.html',
  styleUrl: './display-case.scss',
})
export class DisplayCase {
  private readonly host: ElementRef<HTMLElement> = inject(ElementRef);

  readonly contents = input.required<Contents>();
  /** Those that fit the search. The others stay as shadows, so that everything keeps its place. */
  readonly found = input<ReadonlySet<string> | null>(null);
  /** Only those of this case. */
  readonly gifts = input<readonly LyingGift[]>([]);
  readonly name = input('');
  /** Without this it is only a picture. */
  readonly choosable = input(true);
  /** While somebody looks into a column, only the picture is left, which is what is zoomed. */
  readonly closeUp = input(false);
  /** Counted from 0. */
  readonly sectionChosen = output<number>();

  protected readonly prefix = `display-${++created}-`;
  protected readonly picture = PICTURE;
  protected readonly nameOf = nameOf;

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
            ? `${section.label}, ${countOf(fitting.length)}${brands.length ? `: ${brands.join(', ')}` : ''}`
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

  protected choose(section: number, event?: Event): void {
    event?.preventDefault();
    this.sectionChosen.emit(section);
  }
}
