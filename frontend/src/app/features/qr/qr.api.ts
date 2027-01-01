import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { problemCode } from '../../core/api/problem';
import { labels } from '../../shared/i18n/i18n';

export const LABEL_STATUSES = labels({
  AVAILABLE: 'Available',
  ASSIGNED: 'Assigned',
  LOST: 'label|Lost',
  RETIRED: 'Retired',
});
export type LabelStatus = keyof typeof LABEL_STATUSES;

export const PREVIOUS_LABEL = labels({
  RETIRE: 'It is damaged or thrown away',
  LOST: 'It is lost',
  REUSE: 'I took it off to use it again',
});
export type PreviousLabel = keyof typeof PREVIOUS_LABEL;

export interface QrLabel {
  id: string;
  origin: 'GENERATED' | 'PREPRINTED';
  status: LabelStatus;
  publicCode: string | null;
  payload: string;
  cymbal: { id: string; displayName: string; archived: boolean } | null;
  registeredAt: string;
}

export type LabelAction = 'unassign' | 'lost' | 'found' | 'retire';

@Injectable({ providedIn: 'root' })
export class QrApi {
  private readonly http = inject(HttpClient);

  label(id: string): Promise<QrLabel> {
    return firstValueFrom(this.http.get<QrLabel>(`/api/qr-labels/${id}`));
  }

  /** The one on this cymbal, or null. */
  labelOf(cymbalId: string): Promise<QrLabel | null> {
    return firstValueFrom(this.http.get<QrLabel | null>(`/api/cymbals/${cymbalId}/qr-label`));
  }

  generate(count: number): Promise<QrLabel[]> {
    return this.post<QrLabel[]>('/api/qr-labels/generated', { count });
  }

  registerPreprinted(payload: string): Promise<QrLabel> {
    return this.post<QrLabel>('/api/qr-labels/preprinted', { payload });
  }

  /** The label with exactly this content, or null when the vault doesn't know it. */
  async resolve(payload: string): Promise<QrLabel | null> {
    try {
      return await this.post<QrLabel>('/api/qr-labels/resolve', { payload });
    } catch (error) {
      if (problemCode(error) === 'unknown_code') {
        return null;
      }
      throw error;
    }
  }

  generateFor(cymbalId: string, previousLabel: PreviousLabel | null): Promise<QrLabel> {
    return this.post<QrLabel>(`/api/cymbals/${cymbalId}/qr-label/generated`, { previousLabel });
  }

  linkScanned(
    cymbalId: string,
    payload: string,
    previousLabel: PreviousLabel | null,
  ): Promise<QrLabel> {
    return this.post<QrLabel>(`/api/cymbals/${cymbalId}/qr-label/scanned`, {
      payload,
      previousLabel,
    });
  }

  assign(id: string, cymbalId: string): Promise<unknown> {
    return this.post(`/api/qr-labels/${id}/assign`, { cymbalId });
  }

  act(id: string, action: LabelAction): Promise<unknown> {
    return this.post(`/api/qr-labels/${id}/${action}`, null);
  }

  private post<T>(url: string, body: unknown): Promise<T> {
    return firstValueFrom(this.http.post<T>(url, body));
  }
}
