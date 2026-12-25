import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { Money } from '../../shared/money';
import { labels } from '../../shared/i18n/i18n';

export const METHODS = labels({
  OWN_JUDGEMENT: 'My own judgement',
  COMPARABLE_LISTINGS: 'Similar cymbals on the market',
  PRICE_GUIDE: 'Price guide',
  DEALER_OFFER: 'Offer from a dealer',
  APPRAISAL: 'Appraisal by an expert',
});
export type Method = keyof typeof METHODS;

export const CONFIDENCES = labels({
  LOW: 'A rough guess',
  MEDIUM: 'Fairly sure',
  HIGH: 'Very sure',
});
export type Confidence = keyof typeof CONFIDENCES;

export const LISTING_KINDS = labels({
  ASKED: 'Asking price',
  SOLD: 'Sold for',
});

interface ListingFacts {
  title: string;
  url: string | null;
  kind: keyof typeof LISTING_KINDS;
  seenOn: string;
}

export interface MarketListing extends ListingFacts {
  price: Money;
}

export interface MarketListingInput extends ListingFacts {
  price: number;
  currency: string;
}

export interface ValuationInput {
  amount: number;
  currency: string;
  valuedOn: string;
  method: Method;
  confidence: Confidence;
  listings: MarketListingInput[];
  notes: string | null;
}

export interface Valuation {
  id: string;
  amount: Money;
  valuedOn: string;
  method: Method;
  confidence: Confidence;
  listings: MarketListing[];
  notes: string | null;
  /** The estimate in the reporting currency. */
  reporting: {
    state: 'NONE' | 'ORIGINAL' | 'CONVERTED' | 'WAITING' | 'UNAVAILABLE';
    amount: Money | null;
    rate: number | null;
    rateDate: string | null;
    rateSource: string | null;
    problem: string | null;
  };
}

/** Suggested from listings. Nothing is saved. */
export interface Estimate {
  amount: Money;
  lowest: Money;
  highest: Money;
  used: number;
  asked: number;
  leftOut: number;
}

export interface CymbalValue {
  cymbal: { id: string; displayName: string };
  latest: Valuation;
  /** Null while the cost is not completely known. */
  paid: Money | null;
}

export interface ValuationSummary {
  reportingCurrency: string | null;
  collectionValue: number | null;
  /** How many of the cymbals the value covers. */
  estimated: number;
  cymbals: number;
  incomplete: number;
  /** Only cymbals with both figures. */
  comparison: { cymbals: number; paid: number; estimated: number } | null;
  values: CymbalValue[];
  notEstimated: { id: string; displayName: string }[];
}

@Injectable({ providedIn: 'root' })
export class ValuationApi {
  private readonly http = inject(HttpClient);

  record(cymbalId: string, valuation: ValuationInput): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/cymbals/${cymbalId}/valuations`, valuation));
  }

  remove(id: string): Promise<unknown> {
    return firstValueFrom(this.http.delete(`/api/valuations/${id}`));
  }

  convertAgain(id: string): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/valuations/${id}/conversion/retry`, null));
  }

  estimate(currency: string, listings: MarketListingInput[]): Promise<Estimate> {
    return firstValueFrom(
      this.http.post<Estimate>('/api/valuations/estimate', { currency, listings }),
    );
  }
}
