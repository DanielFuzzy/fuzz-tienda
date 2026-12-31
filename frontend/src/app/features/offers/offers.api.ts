import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { labels } from '../../shared/i18n/i18n';

/** Where an offer stands. Only the first two wait for somebody. */
export const OFFER_STATES = labels({
  PENDING: 'Waiting for the shop',
  COUNTERED: 'The shop proposes a price',
  ACCEPTED: 'Accepted',
  DECLINED: 'Declined',
  WITHDRAWN: 'Taken back',
  EXPIRED: 'Expired without an answer',
  LAPSED: 'The agreed price ran out',
  BOUGHT: 'Bought',
});
export type OfferState = keyof typeof OFFER_STATES;

export const isOpen = (state: OfferState) => state === 'PENDING' || state === 'COUNTERED';

/** An offer as the client who made it sees it. Amounts are in the currency of the cymbal. */
export interface ClientOffer {
  id: string;
  cymbalId: string;
  cymbalName: string;
  asked: number;
  currency: string;
  amount: number;
  message: string | null;
  state: OfferState;
  counter: number | null;
  reply: string | null;
  agreed: number | null;
  createdAt: string;
  answeredAt: string | null;
  /** Until when it waits, or until when the agreed price holds. */
  expiresAt: string;
}

/** An offer as the admins see it, with who made it. */
export interface ShopOffer extends ClientOffer {
  answeredBy: string | null;
  clientName: string;
  /** Empty when the account is gone. */
  clientEmail: string;
  /** Whether the cymbal takes no more offers. */
  fixedPrice: boolean;
  version: number;
}

export interface OfferRules {
  enabled: boolean;
  /** The lowest offer, as a share of the price. */
  minimumPercent: number;
  answerDays: number;
  counterDays: number;
  agreedDays: number;
  triesPerCymbal: number;
  openAtOnce: number;
}

export interface Openness {
  open: boolean;
  answerDays: number;
}

export type Answer = 'accept' | 'decline' | 'counter';

@Injectable({ providedIn: 'root' })
export class OffersApi {
  private readonly http = inject(HttpClient);

  // Clients

  mine(): Promise<ClientOffer[]> {
    return firstValueFrom(this.http.get<ClientOffer[]>('/api/me/offers'));
  }

  make(cymbalId: string, amount: number, message: string): Promise<ClientOffer> {
    return firstValueFrom(
      this.http.post<ClientOffer>('/api/me/offers', { cymbalId, amount, message }),
    );
  }

  /** Takes the price that the shop proposed. */
  takeCounter(id: string): Promise<ClientOffer> {
    return firstValueFrom(this.http.post<ClientOffer>(`/api/me/offers/${id}/accept`, null));
  }

  /** Takes the offer back, or turns down the shop's price. */
  withdraw(id: string): Promise<ClientOffer> {
    return firstValueFrom(this.http.post<ClientOffer>(`/api/me/offers/${id}/withdraw`, null));
  }

  // Admins

  answer(
    offer: ShopOffer,
    how: Answer,
    note: string,
    price: number | null = null,
  ): Promise<unknown> {
    return firstValueFrom(
      this.http.post(`/api/offers/${offer.id}/${how}`, { version: offer.version, note, price }),
    );
  }

  changeRules(enabled: boolean, minimumPercent: number): Promise<OfferRules> {
    return firstValueFrom(
      this.http.put<OfferRules>('/api/offers/rules', { enabled, minimumPercent }),
    );
  }

  fixPrice(cymbalId: string, fixedPrice: boolean): Promise<unknown> {
    return firstValueFrom(this.http.put(`/api/offers/cymbals/${cymbalId}`, { fixedPrice }));
  }
}
