import { HttpClient } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';
import { Observable, firstValueFrom } from 'rxjs';
import { t } from '../../shared/i18n/i18n';

/** Null means "not known". A single day is the last one. */
export interface DeliveryInput {
  shipped: boolean;
  expectedFrom: string | null;
  expectedBy: string | null;
  carrier: string | null;
  trackingNumber: string | null;
}

export interface Delivery extends DeliveryState {
  carrier: string | null;
  trackingNumber: string | null;
  arrivedOn: string | null;
}

interface DeliveryState {
  status: 'ORDERED' | 'SHIPPED' | 'ARRIVED';
  expectedFrom: string | null;
  expectedBy: string | null;
}

export interface OpenDelivery {
  acquisitionId: string;
  cymbal: { id: string; displayName: string };
  delivery: Delivery;
}

/** Today where the owner is, as an ISO date. */
export const today = () => new Date().toLocaleDateString('sv');

/** Negative for days that have passed. */
export function daysUntil(day: string, from = today()): number {
  return Math.round((Date.parse(day) - Date.parse(from)) / 86_400_000);
}

export function isLate(delivery: DeliveryState, from = today()): boolean {
  return delivery.expectedBy !== null && daysUntil(delivery.expectedBy, from) < 0;
}

/** How long it will take, counted from today. */
export function describeWait(delivery: DeliveryState, from = today()): string {
  if (!delivery.expectedBy) {
    return t('Nobody has said when it arrives');
  }
  const last = daysUntil(delivery.expectedBy, from);
  if (last < 0) {
    return last === -1 ? t('1 day late') : t('{0} days late', -last);
  }
  if (last === 0) {
    return t('Expected today');
  }
  const first = delivery.expectedFrom ? daysUntil(delivery.expectedFrom, from) : last;
  if (first <= 0) {
    return last === 1 ? t('Expected by tomorrow') : t('Expected within {0} days', last);
  }
  if (first < last) {
    return t('Expected in {0} to {1} days', first, last);
  }
  return last === 1 ? t('Expected tomorrow') : t('Expected in {0} days', last);
}

/** The carrier's own page for a parcel, for the carriers whose address is known. */
export function trackingPage({
  carrier,
  trackingNumber,
}: Pick<Delivery, 'carrier' | 'trackingNumber'>): string | null {
  const name = carrier?.toLowerCase().replace(/[^a-z]/g, '') ?? '';
  const pages: [string, string][] = [
    ['usps', 'https://tools.usps.com/go/TrackConfirmAction?tLabels='],
    ['ups', 'https://www.ups.com/track?tracknum='],
    ['fedex', 'https://www.fedex.com/fedextrack/?trknbr='],
  ];
  const page = pages.find(([key]) => name.startsWith(key))?.[1];
  return page && trackingNumber
    ? page + encodeURIComponent(trackingNumber.replace(/\s/g, ''))
    : null;
}

@Injectable({ providedIn: 'root' })
export class DeliveriesApi {
  private readonly http = inject(HttpClient);
  private readonly changed = signal(0);
  /** Grows whenever a delivery was changed here. */
  readonly changes = this.changed.asReadonly();

  follow(acquisitionId: string, delivery: DeliveryInput): Promise<unknown> {
    return this.send(this.http.put(`/api/acquisitions/${acquisitionId}/delivery`, delivery));
  }

  unfollow(acquisitionId: string): Promise<unknown> {
    return this.send(this.http.delete(`/api/acquisitions/${acquisitionId}/delivery`));
  }

  arrived(acquisitionId: string, arrivedOn: string): Promise<unknown> {
    return this.send(
      this.http.put(`/api/acquisitions/${acquisitionId}/delivery/arrival`, { arrivedOn }),
    );
  }

  notArrived(acquisitionId: string): Promise<unknown> {
    return this.send(this.http.delete(`/api/acquisitions/${acquisitionId}/delivery/arrival`));
  }

  private async send(request: Observable<unknown>): Promise<unknown> {
    const answer = await firstValueFrom(request);
    this.changed.update((count) => count + 1);
    return answer;
  }
}
