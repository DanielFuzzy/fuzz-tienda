import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { labels } from '../../shared/i18n/i18n';

export const CYMBAL_TYPES = labels({
  CRASH: 'Crash',
  RIDE: 'Ride',
  HI_HAT: 'Hi-hat',
  SPLASH: 'Splash',
  CHINA: 'China',
  CRASH_RIDE: 'Crash/ride',
  EFFECTS: 'Effects',
  BELL: 'Bell',
  GONG: 'Gong',
  OTHER: 'Other',
});
export type CymbalType = keyof typeof CYMBAL_TYPES;

export const GRADES = labels({
  MINT: 'Mint',
  EXCELLENT: 'Excellent',
  VERY_GOOD: 'Very good',
  GOOD: 'Good',
  FAIR: 'Fair',
  POOR: 'Poor',
});
export type Grade = keyof typeof GRADES;

export const DEFECTS = labels({
  CRACK: 'Crack',
  KEYHOLE: 'Keyhole',
  EDGE_DAMAGE: 'Edge damage',
  DENT: 'Dent',
  WARP: 'Warp',
  SCRATCH: 'Scratch',
  CORROSION: 'Corrosion',
  LOGO_WEAR: 'Logo wear',
  OTHER: 'Other',
});
export type DefectType = keyof typeof DEFECTS;

export const ARCHIVE_REASONS = labels({
  SOLD: 'Sold',
  TRADED: 'Traded',
  GIVEN_AWAY: 'Given away',
  LOST: 'Lost',
  STOLEN: 'Stolen',
  DESTROYED: 'Destroyed',
  REGISTERED_BY_MISTAKE: 'Registered by mistake',
});
export type ArchiveReason = keyof typeof ARCHIVE_REASONS;

/** Lists a label map as options for a select, in declaration order. */
export function options<T extends string>(names: Record<T, string>): { value: T; label: string }[] {
  return (Object.keys(names) as T[]).map((value) => ({
    value,
    get label() {
      return names[value];
    },
  }));
}

export interface Page<T> {
  items: T[];
  total: number;
  page: number;
  size: number;
}

export interface Manufacturer {
  id: string;
  name: string;
  country: string | null;
  modelCount: number;
}

export interface CymbalModel {
  id: string;
  manufacturerId: string;
  manufacturerName: string;
  productLine: string;
  name: string;
  type: CymbalType;
  diameterInches: number;
  alloy: string | null;
  cymbalCount: number;
}

export interface CymbalSummary {
  id: string;
  manufacturerName: string;
  productLine: string;
  modelName: string;
  type: CymbalType;
  diameterInches: number;
  nickname: string | null;
  serialNumber: string | null;
  currentGrade: Grade | null;
  status: 'IN_COLLECTION' | 'ARCHIVED';
  registeredAt: string;
}

export type WeightSource = 'MEASURED' | 'ESTIMATED';

export interface CymbalDetails {
  modelId: string;
  nickname: string | null;
  serialNumber: string | null;
  weightGrams: number | null;
  /** Null when nobody said where the weight comes from. */
  weightSource: WeightSource | null;
  productionYear: number | null;
  finish: string | null;
  markings: string | null;
  notes: string | null;
}

export interface Cymbal extends Omit<CymbalDetails, 'modelId'> {
  id: string;
  model: CymbalModel;
  registeredAt: string;
  status: 'IN_COLLECTION' | 'ARCHIVED';
  archiveReason: ArchiveReason | null;
  archivedAt: string | null;
  version: number;
}

/** Worked out, never a measurement. */
export interface WeightEstimate {
  basis: 'SAME_MODEL' | 'PUBLISHED' | 'SAME_LINE' | 'CALCULATED';
  lowest: number;
  likely: number;
  highest: number;
  marginPercent: number;
  confidence: 'GOOD' | 'FAIR' | 'LOW';
  contradictory: boolean;
  /** What a calculation assumed, or null when the thickness isn't known. */
  thickness: keyof typeof THICKNESSES | null;
  own: { id: string; name: string; diameterInches: number; grams: number }[];
  /** Pages that state the weight of this model. */
  sources: { grams: number; url: string }[];
}

/** For a cymbal that is about to be registered. */
export interface WeightSuggestion {
  /** False when the web could not be searched. */
  searched: boolean;
  estimate: WeightEstimate | null;
}

export const THICKNESSES = labels({
  EXTRA_THIN: 'extra thin',
  THIN: 'thin',
  MEDIUM_THIN: 'medium thin',
  MEDIUM: 'medium',
  MEDIUM_HEAVY: 'medium heavy',
  HEAVY: 'heavy',
});

export interface WeightEstimateView {
  /** With this, the estimate only shows how good the rules are. */
  measuredGrams: number | null;
  /** Null when nothing says enough. */
  estimate: WeightEstimate | null;
}

export interface AssessmentInput {
  assessedOn: string;
  grade: Grade;
  defects: { type: DefectType; description: string | null }[];
  notes: string | null;
}

export interface Assessment extends AssessmentInput {
  id: string;
  recordedAt: string;
}

export interface CollectionSummary {
  cymbals: number;
  manufacturers: number;
  withoutAssessment: number;
  byManufacturer: { label: string; count: number }[];
  byType: { label: CymbalType; count: number }[];
}

export type ManufacturerInput = Pick<Manufacturer, 'name' | 'country'>;
export type ModelInput = Pick<
  CymbalModel,
  'manufacturerId' | 'productLine' | 'name' | 'type' | 'diameterInches' | 'alloy'
>;

/** Commands on the collection. Pages read through httpResource with the types above. */
@Injectable({ providedIn: 'root' })
export class CollectionApi {
  private readonly http = inject(HttpClient);

  register(details: CymbalDetails, initialAssessment: AssessmentInput | null): Promise<string> {
    return this.create('/api/cymbals', { details, initialAssessment });
  }

  update(id: string, version: number, details: CymbalDetails): Promise<unknown> {
    return firstValueFrom(this.http.put(`/api/cymbals/${id}`, { version, details }));
  }

  adoptEstimate(id: string, weightGrams: number): Promise<unknown> {
    return firstValueFrom(
      this.http.post(`/api/cymbals/${id}/weight-estimate/adoption`, { weightGrams }),
    );
  }

  assess(id: string, assessment: AssessmentInput): Promise<string> {
    return this.create(`/api/cymbals/${id}/condition-assessments`, assessment);
  }

  archive(id: string, reason: ArchiveReason): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/cymbals/${id}/archive`, { reason }));
  }

  restore(id: string): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/cymbals/${id}/restore`, null));
  }

  createManufacturer(input: ManufacturerInput): Promise<string> {
    return this.create('/api/manufacturers', input);
  }

  updateManufacturer(id: string, input: ManufacturerInput): Promise<unknown> {
    return firstValueFrom(this.http.put(`/api/manufacturers/${id}`, input));
  }

  deleteManufacturer(id: string): Promise<unknown> {
    return firstValueFrom(this.http.delete(`/api/manufacturers/${id}`));
  }

  createModel(input: ModelInput): Promise<string> {
    return this.create('/api/cymbal-models', input);
  }

  updateModel(id: string, input: ModelInput): Promise<unknown> {
    return firstValueFrom(this.http.put(`/api/cymbal-models/${id}`, input));
  }

  deleteModel(id: string): Promise<unknown> {
    return firstValueFrom(this.http.delete(`/api/cymbal-models/${id}`));
  }

  private async create(url: string, body: unknown): Promise<string> {
    return (await firstValueFrom(this.http.post<{ id: string }>(url, body))).id;
  }
}
