import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { CymbalType } from '../collection/collection.api';
import {
  Analyst,
  Confirmation,
  Draft,
  LabelChoice,
  Proposal,
  ProposedField,
} from './ingestion.api';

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
  /** Changes whenever something new is known about it. */
  version: number;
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
  /** What the owner said about all of the photos. */
  note: string | null;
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
export const isBeingRead = (draft: BatchDraft) => draft.status === 'ANALYZING';
/** Waits for the owner. */
export const isReady = (draft: BatchDraft) =>
  !isRegistered(draft) && !isDiscarded(draft) && !isBeingRead(draft);

/** What the owner has seen and agreed to. */
export interface Approval {
  proposals: string[];
  /** Typed where something was missing or wrong. */
  entered: Partial<Record<ProposedField, string>>;
  weighed: boolean;
  label: LabelChoice | null;
}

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

  /** What the analyst should know about all photos. Has to be there before the scan. */
  describe(id: string, note: string): Promise<unknown> {
    return firstValueFrom(this.http.put(`/api/batches/${id}/note`, { note }));
  }

  /** Everything from sorting the photos to reading the details. The photos have to be there. */
  scan(id: string): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/batches/${id}/scan`, null));
  }

  /** Registers one cymbal. */
  approve(id: string, draftId: string, approval: Approval): Promise<{ cymbalId: string }> {
    return firstValueFrom(
      this.http.post<{ cymbalId: string }>(
        `/api/batches/${id}/drafts/${draftId}/approval`,
        approval,
      ),
    );
  }

  /** Has one cymbal read again, with what the owner says about it. */
  correct(id: string, draftId: string, note: string): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/batches/${id}/drafts/${draftId}/note`, { note }));
  }

  /** Without a draft the photos become a cymbal of their own. */
  movePhotos(id: string, photos: string[], draftId: string | null): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/batches/${id}/photos/move`, { photos, draftId }));
  }

  /** Removes the photos that belong to no cymbal. */
  dropLeftPhotos(id: string): Promise<unknown> {
    return firstValueFrom(this.http.delete(`/api/batches/${id}/photos`));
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
