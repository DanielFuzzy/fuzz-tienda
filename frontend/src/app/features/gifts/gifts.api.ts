import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { labels } from '../../shared/i18n/i18n';
import { Figure, GiftPlacement } from './gift-figures';

export const STAGES = labels({
  DRAFT: 'Not started yet',
  SCHEDULED: 'Planned',
  ACTIVE: 'Can be found now',
  PAUSED: 'Paused',
  EXHAUSTED: 'None left',
  EXPIRED: 'Over',
});
export type GiftStage = keyof typeof STAGES;

export const CLAIM_STAGES = labels({
  HELD: 'Kept for the visitor',
  EXPIRED: 'Time is over',
  CONFIRMED: 'Confirmed',
  DELIVERED: 'Handed over',
  RELEASED: 'Given back',
});
export type ClaimStage = keyof typeof CLAIM_STAGES;

export interface GiftDetails {
  name: string;
  /** Visitors read it. */
  description: string | null;
  note: string | null;
  figure: Figure;
  totalQuantity: number;
  startsAt: string;
  endsAt: string;
  holdHours: number;
  placement: GiftPlacement;
}

export interface OwnedGift {
  id: string;
  details: GiftDetails;
  hasPicture: boolean;
  stage: GiftStage;
  available: number;
  reserved: number;
  delivered: number;
  version: number;
}

export interface Claim {
  id: string;
  giftId: string;
  giftName: string;
  code: string;
  stage: ClaimStage;
  foundAt: string;
  heldUntil: string;
}

/** The version makes the browser ask again after a change. */
export const ownPicture = (gift: OwnedGift) => `/api/gifts/${gift.id}/picture?v=${gift.version}`;

@Injectable({ providedIn: 'root' })
export class GiftsApi {
  private readonly http = inject(HttpClient);

  create(details: GiftDetails): Promise<{ id: string }> {
    return firstValueFrom(this.http.post<{ id: string }>('/api/gifts', details));
  }

  edit(id: string, version: number, details: GiftDetails): Promise<unknown> {
    return firstValueFrom(this.http.put(`/api/gifts/${id}`, { version, details }));
  }

  uploadPicture(id: string, file: File): Promise<unknown> {
    return firstValueFrom(
      this.http.put(`/api/gifts/${id}/picture`, file, {
        headers: { 'content-type': 'application/octet-stream' },
      }),
    );
  }

  step(gift: OwnedGift, step: 'pause' | 'resume'): Promise<unknown> {
    return firstValueFrom(
      this.http.post(`/api/gifts/${gift.id}/${step}`, { version: gift.version }),
    );
  }

  handle(claim: Claim, step: 'confirmation' | 'delivery' | 'release'): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/gifts/claims/${claim.id}/${step}`, null));
  }
}
