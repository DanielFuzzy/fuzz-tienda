import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { CymbalType } from '../collection/collection.api';
import { Analyst, Confirmation, Draft, Proposal } from './ingestion.api';

/** Photos of one physical cymbal. Only suggested groups have a confidence and evidence. */
export interface PhotoGroup {
  id: string;
  photos: string[];
  confidence: Proposal['confidence'] | null;
  evidence: string | null;
}

/** What the owner has checked. */
export interface Sheet {
  name: string;
  type: CymbalType;
  diameterInches: number;
  weightGrams: number | null;
  weightMeasured: boolean;
  onItsWay: boolean;
}

export interface BatchDraft {
  id: string;
  status: Draft['status'];
  failure: string | null;
  name: string | null;
  /** Null until the owner has checked it. */
  sheet: Sheet | null;
  /** Something was typed after that, so it has to be saved again. */
  changedSince: boolean;
  cymbalId: string | null;
}

export type BatchStatus = 'COLLECTING' | 'GROUPING' | 'SORTED' | 'FINISHED' | 'DISCARDED';

export interface Batch {
  id: string;
  status: BatchStatus;
  createdAt: string;
  failure: string | null;
  groupedBy: string | null;
  analyst: Analyst;
  groups: PhotoGroup[];
  drafts: BatchDraft[];
}

export interface OpenBatch {
  id: string;
  createdAt: string;
  status: BatchStatus;
  photos: number;
  cymbals: number;
}

export interface Registered {
  draftId: string;
  cymbalId: string | null;
  /** Null when the cymbal is registered. */
  problem: string | null;
}

export interface IntakeCover {
  intakeId: string;
  thumbnail: string;
}

export const isRegistered = (draft: BatchDraft) => draft.status === 'CONFIRMED';
export const isDiscarded = (draft: BatchDraft) => draft.status === 'DISCARDED';
/** Can be registered as it is. */
export const isChecked = (draft: BatchDraft) =>
  !isRegistered(draft) && !isDiscarded(draft) && !!draft.sheet && !draft.changedSince;
export const needsChecking = (draft: BatchDraft) =>
  !isRegistered(draft) && !isDiscarded(draft) && !isChecked(draft);

const idsOf = (groups: PhotoGroup[]) => groups.map(({ id, photos }) => ({ id, photos }));

@Injectable({ providedIn: 'root' })
export class BatchApi {
  private readonly http = inject(HttpClient);

  async start(): Promise<string> {
    return (await firstValueFrom(this.http.post<{ id: string }>('/api/batches', null))).id;
  }

  view(id: string): Promise<Batch> {
    return firstValueFrom(this.http.get<Batch>(`/api/batches/${id}`));
  }

  suggestGroups(id: string): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/batches/${id}/grouping`, null));
  }

  arrange(id: string, groups: PhotoGroup[]): Promise<unknown> {
    return firstValueFrom(
      this.http.put(`/api/batches/${id}/groups`, { groups: idsOf(groups), scan: false }),
    );
  }

  confirmGroups(id: string, groups: PhotoGroup[], scan: boolean): Promise<unknown> {
    return firstValueFrom(
      this.http.post(`/api/batches/${id}/groups/confirmation`, { groups: idsOf(groups), scan }),
    );
  }

  /** The owner has checked this cymbal. It is registered with the batch, not now. */
  saveSheet(id: string, draftId: string, form: string, confirmation: Confirmation) {
    return firstValueFrom(
      this.http.put(`/api/batches/${id}/drafts/${draftId}/sheet`, { form, confirmation }),
    );
  }

  removeDraft(id: string, draftId: string): Promise<unknown> {
    return firstValueFrom(this.http.delete(`/api/batches/${id}/drafts/${draftId}`));
  }

  /** Registers them one by one. Those that are registered already are only reported again. */
  register(id: string, drafts: string[]): Promise<Registered[]> {
    return firstValueFrom(
      this.http.post<Registered[]>(`/api/batches/${id}/registrations`, { drafts }),
    );
  }

  discard(id: string): Promise<unknown> {
    return firstValueFrom(this.http.delete(`/api/batches/${id}`));
  }
}
