import { labels } from '../../shared/i18n/i18n';
import { Money } from '../../shared/money';
import { Drawers } from '../storage/drawers/drawers.api';
import { StorageUnit } from '../storage/storage.api';
import { t } from '../../shared/i18n/i18n';

export const SELLING_OVERVIEW = '/api/selling-overview';

export const SELLING_STATES = labels({
  AVAILABLE_FOR_PURCHASE: 'For sale',
  RESERVED: 'Reserved',
  SOLD: 'Sold',
  IN_COLLECTION_NOT_FOR_SALE: 'Not for sale',
});
export type SellingState = keyof typeof SELLING_STATES;

/** What a cymbal of the collection costs in the shop, or would cost there. */
export interface Selling {
  cymbalId: string;
  availability: SellingState;
  price: Money | null;
}

/** Where every stored cymbal is. What is absent has no place, or was taken out of it. */
export function placesOf(drawers: Drawers, units: readonly StorageUnit[]): Map<string, Place> {
  const places = new Map<string, Place>();
  for (const unit of units) {
    for (const stack of unit.stacks) {
      for (const { id } of stack.cymbals) {
        places.set(id, { kind: 'OTHER', name: `${unit.name} · ${stack.name}` });
      }
    }
  }
  for (const drawer of drawers.drawers) {
    for (const column of drawer.compartments) {
      for (const { id } of column.cymbals) {
        places.set(id, {
          kind: 'CASES',
          name: t('Drawer {0}, C{1}', drawer.number, column.number),
        });
      }
    }
  }
  return places;
}

export interface Place {
  kind: 'CASES' | 'OTHER';
  name: string;
}
