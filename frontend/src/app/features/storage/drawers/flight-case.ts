import { Component, ElementRef, computed, inject, input, output } from '@angular/core';
import { TranslatePipe, t } from '../../../shared/i18n/i18n';
import { COLUMN_SHAPES, PICTURE, StandingShape, standingShapes } from './case-geometry';
import { Column, Drawer, LOAD_LEVELS, countCymbals, describeLoad } from './drawers.api';

let created = 0;

/** The pictures of a cymbal have this radius. */
const PICTURE_RADIUS = 250;
const METALS = ['gold', 'bronze', 'gold', 'dark'];

/**
 * How a cymbal is drawn. The shade of the metal only tells neighbours apart: it follows from the id,
 * so it stays the same, and says nothing about the finish of the real cymbal.
 */
function drawing(id: string, shape: StandingShape) {
  const metal = METALS[[...id].reduce((sum, each) => sum + each.charCodeAt(0), 0) % METALS.length];
  const scale = shape.ry / PICTURE_RADIUS;
  return {
    picture: `/case/cymbal-${shape.view}-${metal}.webp`,
    width: shape.rx / scale,
    transform:
      `translate(${shape.x.toFixed(1)} ${shape.y.toFixed(1)}) rotate(${shape.tilt.toFixed(1)}) ` +
      `scale(${(shape.mirrored ? -scale : scale).toFixed(4)} ${scale.toFixed(4)})`,
  };
}

/** A cymbal that would stand somewhere. The index counts from 0 at the front. */
export interface PreviewCymbal {
  id: string;
  diameterInches: number;
  column: number;
  frontToBack: number;
}

/** A cymbal of a plan. Its index counts everybody of the plan who will stand in the column. */
export interface ProposedCymbal extends PreviewCymbal {
  displayName: string;
  weightKnown: boolean;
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
  private readonly host: ElementRef<HTMLElement> = inject(ElementRef);

  readonly drawer = input.required<Drawer>();
  readonly selected = input<number | null>(null);
  readonly recommended = input<number | null>(null);
  readonly preview = input<PreviewCymbal | null>(null);
  /** Several cymbals at once. Unlike a preview they can be chosen. */
  readonly proposed = input<readonly ProposedCymbal[]>([]);
  /** The proposed cymbal whose outline stands out. */
  readonly highlighted = input<string | null>(null);
  /** Puts a question mark on every cymbal of unknown weight. */
  readonly marksUnknown = input(false);
  readonly columnChosen = output<number>();
  readonly cymbalChosen = output<string>();

  protected readonly prefix = `case-${++created}-`;
  protected readonly picture = PICTURE;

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
        cymbals: cymbals
          .map((each, i) => ({
            ...each,
            ...drawing(each.id, shapes[i]),
            mark:
              this.marksUnknown() && each.weightUnknown
                ? `translate(${shapes[i].x.toFixed(1)} ${(shapes[i].y - shapes[i].ry + 6).toFixed(1)})`
                : null,
          }))
          .reverse(),
      };
    }),
  );

  /** With a preview, the cymbal is shown where it would stand and nowhere else. */
  private contents(column: Column) {
    const preview = this.preview();
    const cymbals = column.cymbals
      .filter((each) => each.id !== preview?.id)
      .map(({ id, diameterInches, displayName, weightGrams }) => ({
        id,
        diameterInches,
        displayName,
        weightUnknown: weightGrams === null,
        imagined: false,
        choosable: true,
      }));
    if (preview?.column === column.number) {
      cymbals.splice(preview.frontToBack, 0, {
        id: preview.id,
        diameterInches: preview.diameterInches,
        displayName: t('It would stand here'),
        weightUnknown: false,
        imagined: true,
        choosable: false,
      });
    }
    // From the front to the back, because every index counts the ones before it.
    for (const each of this.proposedIn(column.number)) {
      cymbals.splice(each.frontToBack, 0, {
        id: each.id,
        diameterInches: each.diameterInches,
        displayName: t('{0}, proposed', each.displayName),
        weightUnknown: !each.weightKnown,
        imagined: true,
        choosable: true,
      });
    }
    return cymbals;
  }

  private proposedIn(column: number): ProposedCymbal[] {
    return this.proposed()
      .filter((each) => each.column === column)
      .sort((a, b) => a.frontToBack - b.frontToBack);
  }

  private describe(column: Column): string {
    const parts = [`C${column.number}`, countCymbals(column.load.cymbals)];
    if (column.load.cymbals) {
      parts.push(describeLoad(column.load), t('load: {0}', LOAD_LEVELS[column.level]));
    }
    const proposed = this.proposedIn(column.number).length;
    if (proposed) {
      parts.push(t('{0} proposed', proposed));
    }
    if (column.number === this.recommended()) {
      parts.push(t('Recommended'));
    }
    return parts.join(', ');
  }

  /** Puts the keyboard on a column. */
  focus(column: number): void {
    const bays = this.host.nativeElement.querySelectorAll<SVGElement>('.hit');
    bays[column - 1]?.focus({ preventScroll: true });
  }

  protected chooseByKey(event: Event, column: number): void {
    event.preventDefault();
    this.columnChosen.emit(column);
  }
}
