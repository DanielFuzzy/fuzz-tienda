import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { t } from '../../../shared/i18n/i18n';
import { CymbalType } from '../../collection/collection.api';
import { Load, LoadLevel, describeIndex } from '../drawers/drawers.api';

export interface PlannedPlace {
  drawerId: string;
  drawerNumber: number;
  compartment: number;
  /** Counts from 0 at the front, once everybody of the plan stands there. */
  frontToBack: number | null;
  companions: number;
  /** The same among the cymbals that stand there at this moment. */
  indexNow: number;
  standingNow: number;
}

export interface PlannedCymbal {
  key: string;
  cymbalId: string | null;
  name: string;
  type: CymbalType;
  diameterInches: number;
  weightGrams: number | null;
  weightMeasured: boolean;
  placedAt: string | null;
  /** Null while no column can take it. */
  place: PlannedPlace | null;
  chosenByOwner: boolean;
  reasons: string[];
  warnings: string[];
  alternatives: { drawerId: string; drawerNumber: number; compartment: number }[];
}

export interface ProjectedDrawer {
  drawerId: string;
  number: number;
  limitGrams: number;
  limitVerified: boolean;
  confirmed: Load;
  projected: Load;
  projectedLevel: LoadLevel;
  columns: { number: number; confirmed: Load; projected: Load }[];
}

/** Proposed places. None of them counts as stored until the owner has confirmed it. */
export interface Plan {
  id: string;
  status:
    | 'DRAFT'
    | 'READY'
    | 'AWAITING_PHYSICAL_PLACEMENT'
    | 'PARTIALLY_CONFIRMED'
    | 'COMPLETED'
    | 'CANCELLED';
  /** The drawers or a cymbal have changed since the places were calculated. */
  outdated: boolean;
  cymbals: PlannedCymbal[];
  drawers: ProjectedDrawer[];
  warnings: string[];
}

export interface OpenPlan {
  id: string;
  createdAt: string;
  waiting: number;
  placed: number;
}

export interface Placed {
  key: string;
  problem: string | null;
}

export function describePlace(place: PlannedPlace): string {
  return t('Drawer {0}, C{1}', place.drawerNumber, place.compartment);
}

export function describePosition(place: PlannedPlace): string {
  return place.frontToBack === null ? '' : describeIndex(place.frontToBack, place.companions);
}

@Injectable({ providedIn: 'root' })
export class PlansApi {
  private readonly http = inject(HttpClient);

  recalculate(id: string): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/storage/plans/${id}/calculation`, null));
  }

  /** Without an index the best position in the column is taken. */
  choose(id: string, key: string, drawerId: string, compartment: number, frontToBack?: number) {
    return firstValueFrom(
      this.http.put(`/api/storage/plans/${id}/cymbals/${key}/place`, {
        drawerId,
        compartment,
        frontToBack: frontToBack ?? null,
      }),
    );
  }

  /** Back to the suggestion. */
  release(id: string, key: string): Promise<unknown> {
    return firstValueFrom(this.http.delete(`/api/storage/plans/${id}/cymbals/${key}/place`));
  }

  /** These cymbals physically stand in their planned places now. */
  confirmPlaced(id: string, cymbals: string[]): Promise<Placed[]> {
    return firstValueFrom(
      this.http.post<Placed[]>(`/api/storage/plans/${id}/placements`, { cymbals }),
    );
  }

  cancel(id: string): Promise<unknown> {
    return firstValueFrom(this.http.delete(`/api/storage/plans/${id}`));
  }
}
