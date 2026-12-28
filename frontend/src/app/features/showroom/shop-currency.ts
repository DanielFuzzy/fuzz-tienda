import { Injectable, computed } from '@angular/core';
import { language } from '../../shared/i18n/i18n';
import { Exhibit } from './showroom.api';

/** The currency in which visitors see prices. It comes with their language. */
@Injectable({ providedIn: 'root' })
export class ShopCurrency {
  readonly code = computed(() => (language() === 'en' ? 'USD' : 'MXN'));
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
