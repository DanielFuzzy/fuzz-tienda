import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { labels } from '../../shared/i18n/i18n';
import { Money } from '../../shared/money';
import { CymbalType, Grade } from '../collection/collection.api';

export const MARKETS = labels({ MEXICO: 'Mexico', UNITED_STATES: 'United States' });
export type Market = keyof typeof MARKETS;
export const MARKET_CURRENCIES: Record<Market, string> = { MEXICO: 'MXN', UNITED_STATES: 'USD' };

/** Null means that the owner has not said it. */
export interface MarketRules {
  market: Market;
  feePercent: number | null;
  shipping: number | null;
  otherCosts: number | null;
  minimumProfit: number | null;
  minimumMarginPercent: number | null;
  /** What a used cymbal is worth, as a part of the price of a new one. */
  usedPercent: number | null;
}

/** Margin is a part of the price, markup a part of the cost. */
export interface Profit {
  price: Money;
  cost: number;
  gross: number;
  marginPercent: number;
  markupPercent: number | null;
  /** Null when none of them is known. */
  sellingCosts: number | null;
  net: number | null;
  netMarginPercent: number | null;
  sellingCostsComplete: boolean;
}

export interface TotalCost {
  /** Null while a part of it can't be told. */
  total: Money | null;
  complete: boolean;
  lines: {
    /** Null for a purchase. */
    purpose: string | null;
    original: Money | null;
    converted: Money | null;
    rate: number | null;
    rateDate: string | null;
    rateSource: string | null;
  }[];
}

export interface MarketView {
  market: Market;
  currency: string;
  cost: TotalCost;
  rules: MarketRules;
  asking: Money | null;
  profit: Profit | null;
  lowestPrice: Money | null;
}

export interface Expense {
  id: string;
  spentOn: string;
  purpose: string;
  amount: Money;
}

export interface Pricing {
  expenses: Expense[];
  markets: MarketView[];
  sales: { soldOn: string; price: Money; cost: TotalCost; profit: Profit | null }[];
}

export interface ExpenseInput {
  spentOn: string;
  purpose: string;
  amount: number;
  currency: string;
}

export const PRICE_KINDS = labels({
  SOLD: 'Sold for this price',
  ASKED: 'Asking price',
  NEW: 'Price of a new one',
});
export type PriceKind = keyof typeof PRICE_KINDS;

export interface MarketPriceInput {
  market: Market;
  kind: PriceKind;
  title: string;
  url: string | null;
  price: number;
  /** The condition of that cymbal. Null when it is unknown. */
  grade: Grade | null;
  seenOn: string;
}

/** A price for the same model that the owner found in a market. */
export interface MarketPrice extends MarketPriceInput {
  id: string;
  origin: 'ENTERED' | 'WEB' | 'WEB_SIMILAR';
  cymbalId: string;
}

export const CONFIDENCES = labels({
  LOW: 'Little certainty',
  MEDIUM: 'Fair certainty',
  HIGH: 'Good certainty',
});

export const REASONS = labels({
  TOO_LITTLE_EVIDENCE:
    'Not a single price was found, used or new, so there is nothing to estimate from.',
  FEW_PRICES: 'Only one or two prices are known, so look at them before you decide.',
  PART_OF_NEW_PRICE:
    'There are no used prices that fit, so it is calculated from what a new one costs, less the usual loss of value.',
  OTHER_CONDITION_COUNTED:
    'The only prices are for cymbals in a very different condition. Adjust the price to this one.',
  FROM_RELATED_SALES:
    'Nothing was found for this model, so it follows your sales of other cymbals of this type and about this size.',
  FROM_SALES: 'Based only on what buyers paid.',
  OLDER_SALES_COUNTED:
    'There are too few recent sales, so sales from more than two years ago count too. Prices may have changed since then.',
  ASKING_PRICES_COUNTED: 'Asking prices are in it. Buyers often pay less than that.',
  SIMILAR_COUNTED:
    'There are too few prices of this model, so similar cymbals count. Look at them before you decide.',
  NOT_ASSESSED: 'The condition of this cymbal is not assessed, so prices of every condition count.',
  DAMAGE_NOT_PRICED:
    'It has damage. Nothing shows how much that takes off, so nothing was taken off.',
  OTHERS_FOR_SALE: 'You offer another one of this model, so the price is a little lower.',
  NOT_SOLD_SO_FAR: 'It has not sold for its present price in two months, so it is not raised.',
  BELOW_TARGET: 'This price does not reach your target.',
  BELOW_COST: 'This price is less than the cymbal cost you.',
  COST_UNKNOWN: 'What it cost is not known, so compare it yourself.',
  NEW_ONE_IS_CHEAPER: 'A new one costs the same or less.',
  OTHERS_ASK_LESS:
    'Others ask less for this model now, so the price follows them and not the earlier sales.',
  OTHERS_ASK_MORE: 'Others ask more for this model now. What buyers really paid counts more.',
});

export const USES = labels({
  COUNTED: 'Counted',
  DUPLICATE: 'Not counted: entered twice',
  TOO_OLD: 'Not counted: older than two years',
  OTHER_CONDITION: 'Not counted: very different condition',
  ONLY_ASKED: 'Not counted, there are enough sales. It only keeps the price from being too high.',
  OTHER_MODEL: 'Not counted: another model',
  NEW_PRICE: 'Only for comparison',
  PART_OF_NEW: 'Counted, less the usual loss of value',
});

export const EVIDENCE_SOURCES = labels({
  OWN_SALE: 'Your sale',
  ENTERED: 'Entered by you',
  VALUATION: 'From a valuation',
  WEB: 'Found on the web',
  WEB_SIMILAR: 'Similar cymbal, found on the web',
  RELATED_SALE: 'Your sale of a related cymbal',
});

export interface PriceEvidenceItem {
  source: keyof typeof EVIDENCE_SOURCES;
  kind: PriceKind;
  title: string;
  url: string | null;
  price: number;
  grade: Grade | null;
  /** The model as the offer names it, and where it is. Null when unknown. */
  offered: string | null;
  place: string | null;
  day: string;
  use: keyof typeof USES;
}

export interface PriceSuggestion {
  id: string;
  market: Market;
  suggestedAt: string;
  /** Null when there was too little evidence, like the range and the confidence. */
  price: number | null;
  lowest: number | null;
  highest: number | null;
  confidence: keyof typeof CONFIDENCES | null;
  evidence: PriceEvidenceItem[];
  /** Suggestions from before it was kept don't have the percentage. */
  inputs?: { usedPercent: number | null };
  reasons: (keyof typeof REASONS)[];
}

export const DECISIONS = labels({
  ACCEPTED: 'Accepted',
  CHANGED: 'Changed',
  REJECTED: 'Rejected',
});
export type DecisionKind = keyof typeof DECISIONS;

export interface SuggestionView {
  suggestion: PriceSuggestion;
  /** Null while the owner hasn't decided. */
  decision: { kind: DecisionKind; approved: number | null; decidedAt: string } | null;
}

/** The search of a market on the web. */
export interface Research {
  available: boolean;
  searching: boolean;
  finishedAt: string | null;
  failed: boolean;
  found: number;
}

export interface MarketSuggestions {
  market: Market;
  currency: string;
  prices: MarketPrice[];
  /** The latest first. */
  suggestions: SuggestionView[];
  /** Null for a market that is never searched. */
  research: Research | null;
}

/** What matters for the price of a cymbal that is not registered yet. */
export interface PricedCymbal {
  manufacturer: string;
  productLine: string;
  modelName: string;
  type: string;
  diameterInches: number;
  grade: string | null;
  defects: number;
  paid: {
    acquiredOn: string | null;
    currency: string;
    price: number;
    shipping: number | null;
    feesAndTaxes: number | null;
  } | null;
}

export interface DraftPriceView extends SuggestionView {
  currency: string;
  /** Approved before the model or the condition changed. */
  approvedBefore: number | null;
  research: Research;
  cost: TotalCost;
  /** At the approved or else the suggested price. Null while the cost is unknown. */
  profit: Profit | null;
}

/** What was described last and its price, or nulls while nobody has described it. */
export interface KnownDraft {
  cymbal: Omit<PricedCymbal, 'paid'> | null;
  price: DraftPriceView | null;
  /** Whether a note can be understood, and whether it can be spoken. */
  notes: boolean;
  speech: boolean;
}

/** A cymbal as far as it is known. Null is unknown. */
export type PartlyKnown = {
  [Field in keyof Omit<PricedCymbal, 'paid' | 'defects'>]: PricedCymbal[Field] | null;
} & { defects: number };

/** What prices would leave of something that isn't bought yet. */
export interface Prospect {
  /** For each price, in the order asked. */
  profits: Profit[];
  /** What reaches the owner's target. Null without one. */
  lowestPrice: Money | null;
}

export interface PastSaleInput {
  manufacturer: string;
  productLine: string;
  modelName: string;
  type: CymbalType;
  diameterInches: number;
  title: string;
  sourceRow: string;
  market: Market;
  soldOn: string;
  price: number;
  grade: Grade | null;
  boughtOn: string | null;
  paid: number | null;
}

/** A sale from before the vault. */
export interface PastSale {
  sale: {
    id: string;
    title: string;
    sourceRow: string;
    soldOn: string;
    price: number;
    boughtOn: string | null;
    paid: number | null;
  };
  /** Null when the model is no longer in the catalog. */
  model: string | null;
  currency: string;
}

/** A suggestion that waits for the owner. */
export interface WaitingPrice {
  cymbalId: string;
  cymbalName: string;
  currency: string;
  suggestion: PriceSuggestion;
  /** A better one may follow. */
  searching: boolean;
}

/** The price to ask from the latest suggestion: the approved one, or the one still to decide. */
export function advisedPrice({ currency, suggestions }: MarketSuggestions): Money | null {
  const [latest] = suggestions;
  const amount = latest?.decision ? latest.decision.approved : latest?.suggestion.price;
  return amount ? { amount, currency } : null;
}

@Injectable({ providedIn: 'root' })
export class PricingApi {
  private readonly http = inject(HttpClient);

  tryOut(cymbalId: string, market: Market, price: number): Promise<Profit> {
    return firstValueFrom(
      this.http.get<Profit>(`/api/cymbals/${cymbalId}/pricing/${market}/profit`, {
        params: { price },
      }),
    );
  }

  /** The cost is the delivered one, in the currency of the market. */
  prospect(market: Market, cost: number, prices: number[]): Promise<Prospect> {
    return firstValueFrom(
      this.http.get<Prospect>(`/api/pricing/markets/${market}/profit`, {
        params: { cost, price: prices },
      }),
    );
  }

  /** Has the price worked out, and the market searched if that was not done lately. */
  describeDraft(draftId: string, cymbal: PricedCymbal): Promise<DraftPriceView> {
    return firstValueFrom(this.http.put<DraftPriceView>(`/api/draft-prices/${draftId}`, cymbal));
  }

  /** Without a price, the suggestion is rejected. */
  decideDraft(
    draftId: string,
    cymbal: PricedCymbal,
    price: number | null,
  ): Promise<DraftPriceView> {
    return firstValueFrom(
      this.http.post<DraftPriceView>(`/api/draft-prices/${draftId}/decision`, { cymbal, price }),
    );
  }

  knownDraft(draftId: string): Promise<KnownDraft> {
    return firstValueFrom(this.http.get<KnownDraft>(`/api/draft-prices/${draftId}`));
  }

  /** What the cymbal is after the owner's note. Keeps nothing. */
  noteOnDraft(draftId: string, cymbal: PartlyKnown, note: string): Promise<PartlyKnown> {
    return firstValueFrom(
      this.http.post<PartlyKnown>(`/api/draft-prices/${draftId}/notes`, { ...cymbal, note }),
    );
  }

  searchForDraft(draftId: string): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/draft-prices/${draftId}/searches`, null));
  }

  tryOutDraft(draftId: string, price: number): Promise<{ profit: Profit | null }> {
    return firstValueFrom(
      this.http.get<{ profit: Profit | null }>(`/api/draft-prices/${draftId}/profit`, {
        params: { price },
      }),
    );
  }

  spend(cymbalId: string, expense: ExpenseInput): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/cymbals/${cymbalId}/expenses`, expense));
  }

  removeExpense(id: string): Promise<unknown> {
    return firstValueFrom(this.http.delete(`/api/expenses/${id}`));
  }

  saveRules({ market, ...rules }: MarketRules): Promise<unknown> {
    return firstValueFrom(this.http.put(`/api/pricing/markets/${market}`, rules));
  }

  suggest(cymbalId: string, market: Market): Promise<unknown> {
    return firstValueFrom(
      this.http.post(`/api/cymbals/${cymbalId}/price-suggestions/${market}`, null),
    );
  }

  searchMarket(cymbalId: string): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/cymbals/${cymbalId}/market-searches`, null));
  }

  /** The price is only for a changed one. */
  decide(id: string, kind: DecisionKind, price: number | null = null): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/price-suggestions/${id}/decision`, { kind, price }));
  }

  enterPrice(cymbalId: string, price: MarketPriceInput): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/cymbals/${cymbalId}/market-prices`, price));
  }

  addPastSale(sale: PastSaleInput): Promise<unknown> {
    return firstValueFrom(this.http.post('/api/past-sales', sale));
  }

  removePastSale(id: string): Promise<unknown> {
    return firstValueFrom(this.http.delete(`/api/past-sales/${id}`));
  }

  removePrice(id: string): Promise<unknown> {
    return firstValueFrom(this.http.delete(`/api/market-prices/${id}`));
  }
}
