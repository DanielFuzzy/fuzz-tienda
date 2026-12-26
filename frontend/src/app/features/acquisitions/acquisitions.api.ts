import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { Money } from '../../shared/money';
import { Delivery } from '../deliveries/deliveries.api';
import { labels } from '../../shared/i18n/i18n';

export const SOURCES = labels({
  FACEBOOK_MARKETPLACE: 'Facebook Marketplace',
  EBAY: 'eBay',
  ONLINE_RETAILER: 'Online shop',
  PRIVATE_SELLER: 'Private seller',
  FLEA_MARKET: 'Flea market',
  LOCAL_SHOP: 'Local shop',
  GIFT: 'Gift',
  TRADE: 'Trade',
  OTHER: 'Somewhere else',
});
export type Source = keyof typeof SOURCES;

/** Null means "not known". Zero means that something was free. */
export interface AcquisitionInput {
  source: Source;
  sourceName: string | null;
  acquiredOn: string | null;
  currency: string | null;
  price: number | null;
  shipping: number | null;
  feesAndTaxes: number | null;
  seller: string | null;
  listingUrl: string | null;
  advertisedCondition: string | null;
  notes: string | null;
}

export interface Acquisition extends AcquisitionInput {
  id: string;
  cymbal: { id: string; displayName: string; archived: boolean };
  /** In the original currency. Null while the price is unknown. */
  total: Money | null;
  /** The total in the reporting currency. */
  reporting: {
    state: 'NONE' | 'ORIGINAL' | 'CONVERTED' | 'WAITING' | 'UNAVAILABLE';
    amount: Money | null;
    rate: number | null;
    rateDate: string | null;
    rateSource: string | null;
    problem: string | null;
  };
  /** Null for a purchase that nobody follows. */
  delivery: Delivery | null;
  version: number;
}

export interface AcquisitionSummary {
  reportingCurrency: string | null;
  collectionCost: number | null;
  /** How many of the cymbals in the collection the cost covers. */
  costKnown: number;
  cymbals: number;
  spentByYear: { year: number | null; amount: number }[];
  spentByCurrency: { total: Money; acquisitions: number }[];
  incomplete: number;
  notRecorded: { id: string; displayName: string }[];
}

export interface Currencies {
  reporting: string | null;
  known: string[];
}

/** What a page says about itself. Suggestions, never facts. */
export interface Listing {
  source: Source;
  title: string | null;
  price: number | null;
  currency: string | null;
  seller: string | null;
  condition: string | null;
}

export function sourceLabel(acquisition: Pick<Acquisition, 'source' | 'sourceName'>): string {
  return acquisition.sourceName ?? SOURCES[acquisition.source];
}

@Injectable({ providedIn: 'root' })
export class AcquisitionsApi {
  private readonly http = inject(HttpClient);

  record(cymbalId: string, details: AcquisitionInput): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/cymbals/${cymbalId}/acquisitions`, details));
  }

  correct(id: string, version: number, details: AcquisitionInput): Promise<unknown> {
    return firstValueFrom(this.http.put(`/api/acquisitions/${id}`, { version, details }));
  }

  remove(id: string): Promise<unknown> {
    return firstValueFrom(this.http.delete(`/api/acquisitions/${id}`));
  }

  convertByHand(id: string, target: string, rate: number): Promise<unknown> {
    return firstValueFrom(this.http.put(`/api/acquisitions/${id}/conversion`, { target, rate }));
  }

  convertAgain(id: string): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/acquisitions/${id}/conversion/retry`, null));
  }

  readListing(url: string): Promise<Listing> {
    return firstValueFrom(this.http.post<Listing>('/api/listings/preview', { url }));
  }

  chooseReportingCurrency(currency: string): Promise<unknown> {
    return firstValueFrom(this.http.put('/api/currencies/reporting', { currency }));
  }
}
