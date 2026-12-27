import { Injectable, signal } from '@angular/core';
import { Exhibit } from './showroom.api';

/** What visitors can choose. The first one is there until they do. */
export const SHOP_CURRENCIES = ['MXN', 'USD'] as const;
export type ShopCurrencyCode = (typeof SHOP_CURRENCIES)[number];

const STORED_AS = 'fuzz-showroom.currency';

function chosenBefore(): ShopCurrencyCode {
  try {
    const stored = localStorage.getItem(STORED_AS);
    return SHOP_CURRENCIES.find((each) => each === stored) ?? SHOP_CURRENCIES[0];
  } catch {
    return SHOP_CURRENCIES[0];
  }
}

/** The currency in which visitors want to see prices. */
@Injectable({ providedIn: 'root' })
export class ShopCurrency {
  private readonly current = signal(chosenBefore());
  readonly code = this.current.asReadonly();

  choose(code: ShopCurrencyCode): void {
    this.current.set(code);
    try {
      localStorage.setItem(STORED_AS, code);
    } catch {
      // It then lasts until the page is closed.
    }
  }
}

/**
 * The same cymbal with its price in another currency. What the owner has set stays next to it. Without
 * a rate for today, the price stays as it was set.
 */
export function pricedIn(one: Exhibit, currency: string): Exhibit {
  const set = one.price;
  const converted = set?.converted?.find((each) => each.currency === currency);
  if (!set || set.currency === currency || !converted) {
    return one;
  }
  return {
    ...one,
    price: {
      amount: converted.amount,
      currency,
      converted: set.converted,
      set: { amount: set.amount, currency: set.currency },
      rateDate: converted.rateDate,
    },
  };
}
