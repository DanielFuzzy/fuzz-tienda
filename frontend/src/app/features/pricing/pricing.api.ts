import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { labels } from '../../shared/i18n/i18n';
import { Money } from '../../shared/money';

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

  spend(cymbalId: string, expense: ExpenseInput): Promise<unknown> {
    return firstValueFrom(this.http.post(`/api/cymbals/${cymbalId}/expenses`, expense));
  }

  removeExpense(id: string): Promise<unknown> {
    return firstValueFrom(this.http.delete(`/api/expenses/${id}`));
  }

  saveRules({ market, ...rules }: MarketRules): Promise<unknown> {
    return firstValueFrom(this.http.put(`/api/pricing/markets/${market}`, rules));
  }
}
