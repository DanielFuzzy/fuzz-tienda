import { labels } from '../../shared/i18n/i18n';

export const FIGURES = labels({
  PICK: 'Guitar pick',
  STICKS: 'Drumsticks',
  CLOTH: 'Cleaning cloth',
  OWN: 'My own picture',
});
export type Figure = keyof typeof FIGURES;

/** Where it lies in the display cases for visitors. Nothing about the owner's own storage. */
export interface GiftPlacement {
  displayCase: number;
  column: number;
  /** From the left side of the column, 0, to the right one, 1. */
  x: number;
  size: number;
  angle: number;
}

/** Null when it needs a picture that is somewhere else. */
export const drawnFigure = (figure: Figure) =>
  figure === 'OWN' ? null : `/gifts/${figure.toLowerCase()}.svg`;
