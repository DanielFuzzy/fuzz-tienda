import { HttpClient } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { labels } from '../../shared/i18n/i18n';
import { Money } from '../../shared/money';
import type { CymbalType } from '../collection/collection.api';

export const CATEGORIES = labels({
  CYMBALS: 'Cymbals',
  DRUMS: 'Drums',
  PERCUSSION: 'Percussion',
  ELECTRIC_GUITARS: 'Electric guitars',
  ACOUSTIC_GUITARS: 'Acoustic guitars',
  BASSES: 'Basses',
  PEDALS: 'Effects pedals',
  AMPLIFIERS: 'Amplifiers',
  MICROPHONES: 'Microphones',
  AUDIO_INTERFACES: 'Audio interfaces',
  STUDIO_MONITORS: 'Studio monitors',
  KEYBOARDS: 'Keyboards',
  SYNTHESIZERS: 'Synthesizers',
  OTHER: 'Other equipment',
});
export type Category = keyof typeof CATEGORIES;

export const CONDITIONS = labels({
  NEW: 'New',
  OPEN_BOX: 'Open box',
  EXCELLENT: 'Excellent',
  VERY_GOOD: 'Very good',
  GOOD: 'Good',
  FAIR: 'Fair',
  FOR_PARTS: 'For parts',
  USED: 'condition|Used',
});
export type Condition = keyof typeof CONDITIONS;

export const FORMATS = labels({
  FIXED_PRICE: 'Buy it now',
  AUCTION: 'Auction',
  BEST_OFFER: 'Best offer',
});
export type Format = keyof typeof FORMATS;

export const PRIORITIES = labels({ LOW: 'Low', NORMAL: 'Normal', HIGH: 'High' });
export type Priority = keyof typeof PRIORITIES;

export const SHELVES = labels({
  NEW: 'New',
  SET_ASIDE: 'Filtered out',
  SAVED: 'Saved',
  CONTACTED: 'Contacted',
  PURCHASED: 'Purchased',
  DISMISSED: 'Dismissed',
  GOOD_DEALS: 'Good deals',
  NOT_DEALS: 'Not good deals',
  OFFERED: 'Offers I sent',
  UNAVAILABLE: 'No longer for sale',
  STALE: 'Too old to show',
  ALL: 'All',
});
export type Shelf = keyof typeof SHELVES;

export const REVIEW_STATES = labels({
  NEW: 'New',
  SAVED: 'Saved',
  CONTACTED: 'Contacted',
  PURCHASED: 'Purchased',
  DISMISSED: 'Dismissed',
});
export type ReviewState = keyof typeof REVIEW_STATES;

export const DECISIONS = labels({
  SAVE: 'Saved',
  CONTACT: 'Marked as contacted',
  PURCHASE: 'Marked as purchased',
  DISMISS: 'Dismissed',
  RESTORE: 'Brought back',
  OFFER_SENT: 'Offer sent',
  OFFER_ACCEPTED: 'Offer accepted',
  OFFER_DECLINED: 'Offer not accepted',
  OFFER_WITHDRAWN: 'Offer noted by mistake',
  GOOD_DEAL: 'Judged a good deal',
  NOT_A_DEAL: 'Judged not a good deal',
});
export type DecisionAction = keyof typeof DECISIONS;

export const REASONS_FOR = labels({
  GOOD_PRICE: 'Good price',
  WANTED_MODEL: 'A model I look for',
  RARE: 'Rare',
  GOOD_CONDITION: 'Good condition',
  SELLS_WELL: 'Sells well',
});
export const REASONS_AGAINST = labels({
  TOO_EXPENSIVE: 'Too expensive',
  SHIPPING_TOO_HIGH: 'Shipping costs too much',
  UNWANTED_MODEL: 'Not a model I want',
  DAMAGED: 'Damaged',
  HARD_TO_SELL: 'Hard to sell',
  UNCLEAR_LISTING: 'Unclear listing',
  WRONG_ITEM: 'Not what I searched for',
});
export type VerdictReason = keyof typeof REASONS_FOR | keyof typeof REASONS_AGAINST;

export const RUN_STATUSES = labels({
  QUEUED: 'Waiting',
  RUNNING: 'Searching',
  RETRYING: 'Trying again later',
  SUCCEEDED: 'Done',
  PARTIAL: 'Stopped early',
  FAILED: 'Failed',
  SKIPPED: 'Left out',
  CANCELLED: 'Stopped',
  NOT_CONFIGURED: 'Source not set up',
});
export type RunStatus = keyof typeof RUN_STATUSES;

export const TRIGGERS = labels({ SCHEDULED: 'On schedule', MANUAL: 'By hand' });

export const SUBSCRIPTION_STATES = labels({
  ACTIVE: 'Running',
  PAUSED: 'Paused',
  ARCHIVED: 'Archived',
});
export type SubscriptionState = keyof typeof SUBSCRIPTION_STATES;

export const CRITERIA = labels({
  CATEGORY: 'Kind of equipment',
  KEYWORDS: 'Keywords',
  BRAND: 'Brand',
  MODEL: 'Model',
  SIZE: 'Size',
  CONDITION: 'Condition',
  PRICE: 'Price',
  ITEM_LOCATION: 'Item location',
  SHIPS_TO: 'Ships to',
  POSTAL_CODE: 'Postal code',
  BUYING_FORMAT: 'Buying format',
});
export type Criterion = keyof typeof CRITERIA;

export const SUPPORT = labels({
  SUPPORTED: 'Used as a filter',
  APPROXIMATED: 'Approximated',
  UNSUPPORTED: 'Not possible here',
});
export type Support = keyof typeof SUPPORT;

export const AVAILABILITY = labels({
  AVAILABLE: 'For sale',
  ENDED: 'No longer for sale',
  UNKNOWN: 'Unknown',
});
export type Availability = keyof typeof AVAILABILITY;

export interface Criteria {
  category: Category;
  keywords: string | null;
  brand: string | null;
  model: string | null;
  size: string | null;
  minCondition: Condition | null;
  minPrice: number | null;
  maxPrice: number | null;
  currency: string | null;
  itemCountry: string | null;
  shipsToCountry: string | null;
  shipsToPostalCode: string | null;
  buyingFormats: Format[];
  /** Words that a find must not have in its title. */
  leftOut: string[];
}

export interface Schedule {
  kind: 'EVERY_HOURS' | 'DAILY';
  hours: number | null;
  at: string | null;
  zone: string;
}

export interface CriterionSupport {
  criterion: Criterion;
  support: Support;
  note: string | null;
}

export interface Subscription {
  id: string;
  definitionId: string;
  provider: string;
  providerName: string;
  providerReady: boolean;
  marketplace: string;
  settings: Record<string, string>;
  schedule: Schedule;
  state: SubscriptionState;
  nextRunAt: string;
  lastRunAt: string | null;
  lastSuccessAt: string | null;
  lastOutcome: RunStatus | null;
  consecutiveFailures: number;
  openExecutionId: string | null;
  support: CriterionSupport[];
  version: number;
}

export interface SearchDefinition {
  id: string;
  name: string;
  notes: string | null;
  priority: Priority;
  criteria: Criteria;
  archived: boolean;
  createdAt: string;
  updatedAt: string;
  version: number;
  subscriptions: Subscription[];
  newOffers: number;
}

export interface Marketplace {
  id: string;
  name: string;
  currency: string;
  country: string;
}

export interface Execution {
  id: string;
  subscriptionId: string;
  definitionId: string;
  definitionName: string | null;
  provider: string;
  marketplace: string;
  trigger: 'SCHEDULED' | 'MANUAL';
  status: RunStatus;
  queuedAt: string;
  startedAt: string | null;
  finishedAt: string | null;
  attempts: number;
  pages: number;
  found: number;
  newOffers: number;
  updatedOffers: number;
  duplicates: number;
  rejected: number;
  calls: number;
  quotaRemaining: number | null;
  errorCode: string | null;
  errorDetail: string | null;
  criteriaNotes: string[];
}

export interface Provider {
  key: string;
  name: string;
  environment: string | null;
  status: 'READY' | 'NOT_CONFIGURED';
  missingSettings: string[];
  marketplaces: Marketplace[];
  capabilities: string[];
  settings: { key: string; label: string; hint: string }[];
  policy: {
    freshnessMinutes: number;
    keepsHistory: boolean;
    retentionDays: number;
    allowsAi: boolean;
    allowsPricing: boolean;
    attribution: string;
    notes: string | null;
  };
  dailyCalls: number | null;
  callsToday: number;
  pagesPerRun: number;
  subscriptions: number;
  lastExecution: Execution | null;
}

export interface Offer {
  id: string;
  provider: string;
  providerName: string;
  attribution: string;
  marketplace: string;
  externalId: string;
  url: string | null;
  hidden: boolean;
  removed: boolean;
  title: string | null;
  imageUrl: string | null;
  category: Category | null;
  condition: Condition | null;
  conditionText: string | null;
  price: Money | null;
  shipping: Money | null;
  buyingFormats: Format[];
  itemCountry: string | null;
  listedAt: string | null;
  endsAt: string | null;
  availability: Availability;
  firstSeenAt: string;
  lastSeenAt: string;
  lastCheckedAt: string;
  freshUntil: string;
  canRefresh: boolean;
  state: ReviewState;
  note: string | null;
  verdict: Verdict | null;
  /** The offer that the owner sent on the marketplace, if any. */
  proposal: Proposal | null;
  reviewVersion: number;
  /** Only for cymbals with a price, and only while the content is shown. */
  quote: Quote | null;
  /** Why the rules take it for no cymbal. The word is one of our own list, in English. */
  setAside: { reason: 'TITLE_WORD' | 'LISTED_ELSEWHERE' | 'OWN_WORD'; word: string | null } | null;
}

export type QuoteStatus =
  'QUOTED' | 'NEEDS_DIAMETER' | 'NO_RATE' | 'ASK_ESTAFETA' | 'TOO_HEAVY' | 'TOO_LARGE';

export interface Box {
  length: number;
  width: number;
  height: number;
}

/** What a cymbal costs delivered in Mexico, imported with Estafeta. Amounts in US dollars. */
export interface Quote {
  status: QuoteStatus;
  total: Money | null;
  totalInPesos: Money | null;
  pesoRateDate: string | null;
  price: Money | null;
  shipping: Money | null;
  salesTax: Money | null;
  fee: Money | null;
  importTax: Money | null;
  iva: Money | null;
  importTaxPercent: number | null;
  salesTaxPercent: number;
  withoutShipping: boolean;
  original: Money | null;
  originalRateDate: string | null;
  diameterInches: number | null;
  diameterFrom: 'OWNER' | 'TITLE' | 'SEARCH' | 'UNKNOWN';
  type: CymbalType | null;
  typeFrom: 'TITLE' | 'SEARCH' | 'UNKNOWN';
  pair: boolean;
  grams: number | null;
  gramsFrom: 'OWNER' | 'ESTIMATE' | 'UNKNOWN';
  box: Box | null;
  boxFrom: 'OWNER' | 'DIAMETER' | null;
  volumetricKilos: number | null;
  chargeableKilos: number | null;
  madeIn: string | null;
  madeInFrom: 'OWNER' | 'TITLE' | 'UNKNOWN';
  auction: boolean;
  outsideUs: boolean;
  itemCountry: string | null;
  shippingForLaredo: boolean;
  shippingFor: string | null;
  ratesChecked: string;
  correction: {
    diameterInches: number | null;
    grams: number | null;
    box: Box | null;
    madeIn: string | null;
    changedAt: string;
  } | null;
  shippingOriginal: Money | null;
  realKilos: number | null;
  salesTaxBase: number | null;
  feeBase: number | null;
  extraKilos: number | null;
  longestCm: number | null;
  girthCm: number | null;
  rates: Rates;
}

/** The rates of Estafeta Members that every quote uses. Percentages as 8.25, amounts in USD. */
export interface Rates {
  checked: string;
  warehouse: string;
  salesTaxPercent: number;
  salesTaxOnShipping: boolean;
  lowFeeUpTo: number;
  lowFee: number;
  fee: number;
  kilosIncluded: number;
  perKilo: number;
  volumetricDivisor: number;
  northAmerica: string[];
  taxFreeUpTo: number;
  lowerImportTaxUpTo: number;
  lowerImportTaxPercent: number;
  higherImportTaxPercent: number;
  otherImportTaxPercent: number;
  ivaPercent: number;
  mostValue: number;
  mostKilos: number;
  longestCm: number;
  mostGirthCm: number;
  boxMarginCm: number;
  boxHeightCm: number;
}

/** A cymbal that is no find, described by hand, to work out what it costs delivered. */
export interface DescribedCymbal {
  price: number | null;
  currency: string;
  shipping: number | null;
  auction: boolean;
  itemCountry: string | null;
  brand: string | null;
  model: string | null;
  type: CymbalType | null;
  diameterInches: number | null;
  grams: number | null;
  boxLength: number | null;
  boxWidth: number | null;
  boxHeight: number | null;
  madeIn: string | null;
}

/** What the owner says instead of what was read or estimated. Empty means estimated again. */
export interface CorrectionInput {
  diameterInches: number | null;
  grams: number | null;
  boxLength: number | null;
  boxWidth: number | null;
  boxHeight: number | null;
  madeIn: string | null;
}

/** An offer that the owner sent to the seller, and the answer, both as the owner noted them. */
export const PROPOSALS = labels({
  WAITING: 'Offer waiting',
  ACCEPTED: 'Offer accepted',
  DECLINED: 'Offer not accepted',
});

export interface Proposal {
  amount: Money;
  sentAt: string;
  answer: keyof typeof PROPOSALS;
  answeredAt: string | null;
}

/** What the owner decided about a deal, in the owner's own words. */
export interface Verdict {
  good: boolean;
  reasons: VerdictReason[];
  item: string | null;
  most: Money | null;
  judgedAt: string;
}

export interface VerdictInput {
  good: boolean;
  reasons: VerdictReason[];
  item: string | null;
  most: number | null;
  currency: string | null;
}

export interface Verdicts {
  good: number;
  notGood: number;
  reasons: Partial<Record<VerdictReason, number>>;
}

export const DAMAGES = labels({
  crack: 'Crack',
  keyhole: 'Keyhole',
  dent: 'Dent',
  'edge damage': 'Edge damage',
  repair: 'Repair',
});

/** Which cymbal a listing offers, as far as it says. */
export interface CymbalReading {
  manufacturer: string | null;
  productLine: string | null;
  modelName: string | null;
  type: CymbalType | null;
  diameterInches: number | null;
  grade: string | null;
  damage: (keyof typeof DAMAGES)[];
  /** More than one cymbal, so one price fits none. */
  several: boolean;
}

export interface OfferDetail {
  offer: Offer;
  snapshots: {
    observedAt: string;
    price: Money | null;
    shipping: Money | null;
    availability: Availability;
  }[];
  sightings: {
    subscriptionId: string;
    definitionId: string;
    definitionName: string;
    provider: string;
    marketplace: string;
    firstSeenAt: string;
    lastSeenAt: string;
  }[];
  decisions: { action: DecisionAction; reason: string | null; decidedAt: string }[];
}

export interface Overview {
  activeSubscriptions: number;
  pausedSubscriptions: number;
  failingSubscriptions: number;
  searches: number;
  offers: Record<ReviewState, number>;
  nextRunAt: string | null;
  providers: Provider[];
  recentExecutions: Execution[];
}

export interface Page<T> {
  items: T[];
  total: number;
  page: number;
  size: number;
}

export interface SearchInput {
  name: string;
  notes: string | null;
  priority: Priority;
  criteria: Criteria;
}

export interface SubscriptionInput {
  provider: string;
  marketplace: string;
  settings: Record<string, string>;
  schedule: Schedule;
}

/** Only an address of the provider, and only https. Anything else is not shown as a link. */
export function safeLink(address: string | null): string | null {
  if (!address) {
    return null;
  }
  try {
    return new URL(address).protocol === 'https:' ? address : null;
  } catch {
    return null;
  }
}

@Injectable({ providedIn: 'root' })
export class ScoutApi {
  private readonly http = inject(HttpClient);

  /** Selling prices in pesos estimated on this page, by the id of the find. */
  readonly estimates = signal<Readonly<Record<string, number | null>>>({});

  create(search: SearchInput, subscriptions: SubscriptionInput[]): Promise<{ id: string }> {
    return firstValueFrom(
      this.http.post<{ id: string }>('/api/marketwatch/search-definitions', {
        search,
        subscriptions,
      }),
    );
  }

  edit(id: string, version: number, search: SearchInput): Promise<unknown> {
    return firstValueFrom(
      this.http.put(`/api/marketwatch/search-definitions/${id}`, { version, search }),
    );
  }

  copy(id: string): Promise<{ id: string }> {
    return firstValueFrom(
      this.http.post<{ id: string }>(`/api/marketwatch/search-definitions/${id}/copy`, {}),
    );
  }

  archive(search: SearchDefinition, step: 'archive' | 'restore'): Promise<unknown> {
    return firstValueFrom(
      this.http.post(`/api/marketwatch/search-definitions/${search.id}/${step}`, {
        version: search.version,
      }),
    );
  }

  subscribe(id: string, subscription: SubscriptionInput): Promise<{ id: string }> {
    return firstValueFrom(
      this.http.post<{ id: string }>(
        `/api/marketwatch/search-definitions/${id}/subscriptions`,
        subscription,
      ),
    );
  }

  change(subscription: Subscription, input: SubscriptionInput): Promise<unknown> {
    return firstValueFrom(
      this.http.put(`/api/marketwatch/subscriptions/${subscription.id}`, {
        version: subscription.version,
        marketplace: input.marketplace,
        settings: input.settings,
        schedule: input.schedule,
      }),
    );
  }

  step(subscription: Subscription, step: 'pause' | 'resume' | 'archive'): Promise<unknown> {
    return firstValueFrom(
      this.http.post(`/api/marketwatch/subscriptions/${subscription.id}/${step}`, {
        version: subscription.version,
      }),
    );
  }

  run(subscription: Subscription): Promise<{ id: string }> {
    return firstValueFrom(
      this.http.post<{ id: string }>(`/api/marketwatch/subscriptions/${subscription.id}/run`, {}),
    );
  }

  translate(criteria: Criteria): Promise<Record<string, CriterionSupport[]>> {
    return firstValueFrom(
      this.http.post<Record<string, CriterionSupport[]>>('/api/marketwatch/translation', criteria),
    );
  }

  test(provider: string): Promise<{ ok: boolean; message: string }> {
    return firstValueFrom(
      this.http.post<{ ok: boolean; message: string }>(
        `/api/marketwatch/providers/${provider}/test`,
        {},
      ),
    );
  }

  /** Notes an offer that the owner sent on the marketplace. */
  propose(offer: Offer, amount: number): Promise<Offer> {
    return firstValueFrom(
      this.http.put<Offer>(`/api/marketwatch/opportunities/${offer.id}/proposal`, {
        version: offer.reviewVersion,
        amount,
      }),
    );
  }

  answerProposal(offer: Offer, accepted: boolean): Promise<Offer> {
    return firstValueFrom(
      this.http.post<Offer>(`/api/marketwatch/opportunities/${offer.id}/proposal/answer`, {
        version: offer.reviewVersion,
        accepted,
      }),
    );
  }

  withdrawProposal(offer: Offer): Promise<Offer> {
    return firstValueFrom(
      this.http.delete<Offer>(`/api/marketwatch/opportunities/${offer.id}/proposal`, {
        params: { version: offer.reviewVersion },
      }),
    );
  }

  decide(offer: Offer, action: DecisionAction, reason: string | null): Promise<unknown> {
    return firstValueFrom(
      this.http.post(`/api/marketwatch/opportunities/${offer.id}/decisions`, {
        version: offer.reviewVersion,
        action,
        reason,
      }),
    );
  }

  /** Brings back a find that the rules took for no cymbal. */
  confirmCymbal(offer: Offer): Promise<Offer> {
    return firstValueFrom(
      this.http.post<Offer>(`/api/marketwatch/opportunities/${offer.id}/cymbal`, {}),
    );
  }

  judge(offer: Offer, verdict: VerdictInput): Promise<Offer> {
    return firstValueFrom(
      this.http.put<Offer>(`/api/marketwatch/opportunities/${offer.id}/verdict`, {
        version: offer.reviewVersion,
        ...verdict,
      }),
    );
  }

  note(offer: Offer, note: string | null): Promise<unknown> {
    return firstValueFrom(
      this.http.put(`/api/marketwatch/opportunities/${offer.id}/note`, {
        version: offer.reviewVersion,
        note,
      }),
    );
  }

  quote(cymbal: DescribedCymbal): Promise<Quote> {
    return firstValueFrom(this.http.post<Quote>('/api/marketwatch/quotes', cymbal));
  }

  correct(offer: Offer, correction: CorrectionInput): Promise<Offer> {
    return firstValueFrom(
      this.http.put<Offer>(`/api/marketwatch/opportunities/${offer.id}/quote`, correction),
    );
  }

  refresh(offer: Offer): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/marketwatch/opportunities/${offer.id}/refresh`, {}));
  }
}
