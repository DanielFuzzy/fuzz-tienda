import { Component, computed, input, output } from '@angular/core';
import { TranslatePipe, t } from '../../../shared/i18n/i18n';
import { COLUMN_SHAPES, standingShapes } from './case-geometry';
import { Column, Drawer, LOAD_LEVELS, countCymbals, describeLoad } from './drawers.api';

let created = 0;

/** A cymbal that would stand somewhere. The index counts from 0 at the front. */
export interface PreviewCymbal {
  id: string;
  diameterInches: number;
  column: number;
  frontToBack: number;
}

/**
 * One of the owner's flight cases, open and seen from the front, with its real contents. It only
 * shows what it is given and says what was chosen, so every page that needs the case uses this one.
 */
@Component({
  selector: 'cv-flight-case',
  imports: [TranslatePipe],
  templateUrl: './flight-case.html',
  styleUrl: './flight-case.scss',
})
export class FlightCase {
  readonly drawer = input.required<Drawer>();
  readonly selected = input<number | null>(null);
  readonly recommended = input<number | null>(null);
  readonly preview = input<PreviewCymbal | null>(null);
  readonly columnChosen = output<number>();
  readonly cymbalChosen = output<string>();

  protected readonly prefix = `case-${++created}-`;
  protected readonly grooves = [0.86, 0.7, 0.54, 0.38];

  protected readonly columns = computed(() =>
    this.drawer().compartments.map((column) => {
      const cymbals = this.contents(column);
      const shapes = standingShapes(
        column.number,
        cymbals.map((each) => each.diameterInches),
      );
      return {
        ...COLUMN_SHAPES[column.number - 1],
        column,
        description: this.describe(column),
        // The one in front is drawn last, over the others.
        cymbals: cymbals.map((each, i) => ({ ...each, shape: shapes[i] })).reverse(),
      };
    }),
  );

  /** With a preview, the cymbal is shown where it would stand and nowhere else. */
  private contents(column: Column) {
    const preview = this.preview();
    const cymbals = column.cymbals
      .filter((each) => each.id !== preview?.id)
      .map((each) => ({ ...each, preview: false }));
    if (preview?.column === column.number) {
      const { id, diameterInches } = preview;
      cymbals.splice(preview.frontToBack, 0, {
        id,
        diameterInches,
        displayName: t('It would stand here'),
        preview: true,
      } as (typeof cymbals)[number]);
    }
    return cymbals;
  }

  private describe(column: Column): string {
    const parts = [`C${column.number}`, countCymbals(column.load.cymbals)];
    if (column.load.cymbals) {
      parts.push(describeLoad(column.load), t('load: {0}', LOAD_LEVELS[column.level]));
    }
    if (column.number === this.recommended()) {
      parts.push(t('Recommended'));
    }
    return parts.join(', ');
  }

  protected chooseByKey(event: Event, column: number): void {
    event.preventDefault();
    this.columnChosen.emit(column);
  }
}
