import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { CymbalType } from '../collection/collection.api';
import { labels, t } from '../../shared/i18n/i18n';

export const UNIT_KINDS = labels({
  CASE: 'Case',
  BAG: 'Bag',
  RACK: 'Rack',
  SHELF: 'Shelf',
  OTHER: 'Other',
});
export type UnitKind = keyof typeof UNIT_KINDS;

export interface UnitInput {
  name: string;
  kind: UnitKind;
  maxWeightGrams: number | null;
  notes: string | null;
}

export interface StackInput {
  name: string;
  maxCymbals: number;
  maxDiameterInches: number | null;
  allowedTypes: CymbalType[];
  notes: string | null;
}

export interface StoredCymbal {
  id: string;
  displayName: string;
  diameterInches: number;
}

/** Cymbals are listed from bottom to top. */
export interface Stack extends StackInput {
  id: string;
  cymbals: StoredCymbal[];
}

export interface StorageUnit extends UnitInput {
  id: string;
  knownWeightGrams: number;
  cymbalsWithoutWeight: number;
  version: number;
  stacks: Stack[];
}

export interface CymbalStorage {
  location: {
    unitId: string;
    unitName: string;
    stackId: string;
    stackName: string;
    position: number;
    stackSize: number;
  } | null;
  history: {
    unitName: string;
    stackName: string;
    placedAt: string;
    endedAt: string | null;
    inDrawer: boolean;
  }[];
}

export interface Suggestion {
  unitName: string;
  stackId: string;
  stackName: string;
  position: number;
  othersInStack: number;
  unitVersion: number;
  reasons: string[];
}

export interface Advice {
  suggestions: Suggestion[];
  rejections: { unitName: string; stackName: string; reason: string }[];
}

interface CymbalReference {
  id: string;
  displayName: string;
}

export interface StorageSummary {
  stored: number;
  capacity: number;
  notStored: CymbalReference[];
  recentlyPlaced: {
    cymbal: CymbalReference;
    unitName: string;
    stackName: string;
    placedAt: string;
  }[];
}

/** Says where a cymbal goes among the others. Positions count from 0 at the bottom. */
export function describePosition(position: number, others: number): string {
  if (others === 0) {
    return t('as the only cymbal');
  }
  if (position === others) {
    return t('on top');
  }
  return position === 0 ? t('at the bottom') : t('as number {0} from the bottom', position + 1);
}

@Injectable({ providedIn: 'root' })
export class StorageApi {
  private readonly http = inject(HttpClient);

  createUnit(unit: UnitInput, stacks: StackInput[]): Promise<unknown> {
    return firstValueFrom(this.http.post('/api/storage/units', { unit, stacks }));
  }

  changeUnit(id: string, version: number, unit: UnitInput): Promise<unknown> {
    return firstValueFrom(this.http.put(`/api/storage/units/${id}`, { version, unit }));
  }

  removeUnit(id: string): Promise<unknown> {
    return firstValueFrom(this.http.delete(`/api/storage/units/${id}`));
  }

  addStack(unitId: string, stack: StackInput): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/storage/units/${unitId}/stacks`, stack));
  }

  changeStack(unitId: string, id: string, version: number, stack: StackInput): Promise<unknown> {
    return firstValueFrom(
      this.http.put(`/api/storage/units/${unitId}/stacks/${id}`, { version, stack }),
    );
  }

  removeStack(unitId: string, id: string): Promise<unknown> {
    return firstValueFrom(this.http.delete(`/api/storage/units/${unitId}/stacks/${id}`));
  }

  /** Records a move that has physically happened. */
  confirmMove(
    cymbalId: string,
    stackId: string,
    position: number,
    unitVersion: number,
  ): Promise<unknown> {
    return firstValueFrom(
      this.http.post(`/api/cymbals/${cymbalId}/storage/moves`, { stackId, position, unitVersion }),
    );
  }

  confirmTakenOut(cymbalId: string): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/cymbals/${cymbalId}/storage/removal`, null));
  }
}
