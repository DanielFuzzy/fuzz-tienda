import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { CymbalType } from '../../collection/collection.api';
import { Phrase, labels, localNumber, t } from '../../../shared/i18n/i18n';

/** Unmeasured weights are kept apart, and unknown ones are only counted. */
export interface Load {
  cymbals: number;
  measuredGrams: number;
  estimatedGrams: number;
  withMeasuredWeight: number;
  withEstimatedWeight: number;
  withUnknownWeight: number;
}

export const LOAD_LEVELS = labels({
  EMPTY: 'Empty',
  UNKNOWN: 'load|Unknown',
  LOW: 'load|Low',
  MEDIUM: 'load|Medium',
  HIGH: 'load|High',
});
export type LoadLevel = keyof typeof LOAD_LEVELS;

export interface StandingCymbal {
  id: string;
  displayName: string;
  type: CymbalType;
  diameterInches: number;
  weightGrams: number | null;
  weightMeasured: boolean;
}

export interface ColumnLimits {
  maxWeightGrams: number | null;
  maxCymbals: number | null;
  maxDiameterInches: number | null;
  notes: string | null;
}

/** One padded column, C1 to C8. The cymbals are listed from front to back. */
export interface Column {
  id: string;
  number: number;
  limits: ColumnLimits;
  load: Load;
  level: LoadLevel;
  levelBasis: 'LIMIT' | 'COMPARISON';
  /** The used part of the limits, or null when there are none. */
  share: number | null;
  cymbals: StandingCymbal[];
}

export interface DrawerSettings {
  limitGrams: number;
  limitVerified: boolean;
  notes: string | null;
}

export type BalanceState = 'EMPTY' | 'BALANCED' | 'LEFT_HEAVIER' | 'RIGHT_HEAVIER';

export interface Drawer extends DrawerSettings {
  id: string;
  number: number;
  version: number;
  load: Load;
  level: LoadLevel;
  balance: { left: Load; right: Load; state: BalanceState; byWeight: boolean };
  compartments: Column[];
}

interface CymbalReference {
  id: string;
  displayName: string;
}

export interface TakenOut {
  cymbal: CymbalReference;
  drawerId: string;
  drawerNumber: number;
  compartment: number;
  frontToBack: number;
  drawerVersion: number;
  reason: string | null;
  takenOutAt: string;
}

export interface Drawers {
  collection: number;
  load: Load;
  drawers: Drawer[];
  takenOut: TakenOut[];
  notStored: CymbalReference[];
}

export interface DrawerPlace {
  drawerId: string;
  drawerNumber: number;
  drawerVersion: number;
  compartment: number;
  frontToBack: number;
  cymbalsInCompartment: number;
  /** These have to be moved aside to take it out. */
  inFront: CymbalReference[];
}

export const MOVEMENT_KINDS = labels({
  PLACED: 'Stored',
  MOVED: 'Moved',
  REORDERED: 'Reordered',
  TAKEN_OUT: 'Taken out',
  RETURNED: 'Returned',
  LEFT_COLLECTION: 'Left the collection',
});

interface NamedPlace {
  unitName: string;
  placeName: string;
  frontToBack: number | null;
}

export interface Movement {
  cymbal: CymbalReference;
  kind: keyof typeof MOVEMENT_KINDS;
  from: NamedPlace | null;
  to: NamedPlace | null;
  reason: string | null;
  occurredAt: string;
}

export interface CymbalInDrawers {
  place: DrawerPlace | null;
  takenOut: TakenOut | null;
  movements: Movement[];
}

export interface PlaceOption {
  drawerId: string;
  drawerNumber: number;
  drawerVersion: number;
  compartment: number;
  /** Counts from 0 at the front, among the other cymbals. */
  frontToBack: number;
  current: boolean;
  drawerBefore: Load;
  drawerAfter: Load;
  compartmentBefore: Load;
  compartmentAfter: Load;
  reasons: string[];
}

/** All possible places, best first. */
export interface DrawerAdvice {
  cymbal: StandingCymbal;
  options: PlaceOption[];
  rejections: { drawerNumber: number; compartment: number; reason: string }[];
  warnings: string[];
}

export interface Rebalance {
  cymbal: StandingCymbal;
  from: DrawerPlace;
  to: PlaceOption;
}

/** A column of one of the drawers. */
export interface Spot {
  drawer: number;
  column: number;
}

export function sameSpot(a: Spot | null, b: Spot | null): boolean {
  return a?.drawer === b?.drawer && a?.column === b?.column;
}

export function kilograms(grams: number): string {
  return `${localNumber(grams / 1000, '1.0-2')} kg`;
}

/** Everything known about a load, without passing off estimates as measurements. */
export function describeLoad(load: Load): string {
  const parts = [t('{0} measured', kilograms(load.measuredGrams))];
  if (load.withEstimatedWeight) {
    parts.push(t('{0} estimated', kilograms(load.estimatedGrams)));
  }
  if (load.withUnknownWeight) {
    parts.push(t('{0} of unknown weight', load.withUnknownWeight));
  }
  return parts.join(', ');
}

export function describeWeight(cymbal: Pick<StandingCymbal, 'weightGrams' | 'weightMeasured'>) {
  if (cymbal.weightGrams === null) {
    return t('weight unknown');
  }
  const grams = `${localNumber(cymbal.weightGrams)} g`;
  return cymbal.weightMeasured ? grams : t('{0}, not measured', grams);
}

export function countCymbals(count: number): string {
  return count === 1 ? t('1 cymbal') : t('{0} cymbals', count);
}

/** Says where a cymbal stands among the others. The index counts from 0 at the front. */
export function describeIndex(index: number, others: number): string {
  if (others === 0) {
    return t('as the only cymbal');
  }
  if (index === 0) {
    return t('at the front');
  }
  return index === others ? t('at the back') : t('as number {0} from the front', index + 1);
}

export const BALANCES: Record<BalanceState, Phrase> = {
  EMPTY: 'Nothing to compare',
  BALANCED: 'Balanced',
  LEFT_HEAVIER: 'Left side heavier',
  RIGHT_HEAVIER: 'Right side heavier',
};

@Injectable({ providedIn: 'root' })
export class DrawersApi {
  private readonly http = inject(HttpClient);

  change(drawer: Drawer, settings: DrawerSettings): Promise<unknown> {
    return this.put(`/api/storage/drawers/${drawer.id}`, { version: drawer.version, ...settings });
  }

  limit(drawer: Drawer, column: number, limits: ColumnLimits): Promise<unknown> {
    return this.put(`/api/storage/drawers/${drawer.id}/compartments/${column}`, {
      version: drawer.version,
      ...limits,
    });
  }

  weigh(cymbalId: string, weightGrams: number, weightSource: string | null): Promise<unknown> {
    return this.put(`/api/cymbals/${cymbalId}/weight`, { weightGrams, weightSource });
  }

  /** Records that the cymbal physically stands there: stored, moved or reordered. */
  confirmPlaced(
    cymbalId: string,
    to: { drawerId: string; drawerVersion: number; compartment: number; frontToBack: number },
    reason: string | null = null,
  ): Promise<unknown> {
    const { drawerId, drawerVersion, compartment, frontToBack } = to;
    return this.post(`/api/cymbals/${cymbalId}/drawer/placement`, {
      drawerId,
      drawerVersion,
      compartment,
      frontToBack,
      reason,
    });
  }

  confirmTakenOut(cymbalId: string, drawerVersion: number, reason: string | null) {
    return this.post(`/api/cymbals/${cymbalId}/drawer/removal`, { drawerVersion, reason });
  }

  confirmReturned(cymbalId: string, drawerVersion: number): Promise<unknown> {
    return this.post(`/api/cymbals/${cymbalId}/drawer/return`, { drawerVersion });
  }

  private put(url: string, body: unknown): Promise<unknown> {
    return firstValueFrom(this.http.put(url, body));
  }

  private post(url: string, body: unknown): Promise<unknown> {
    return firstValueFrom(this.http.post(url, body));
  }
}
