import { labels, localNumber, t } from '../../shared/i18n/i18n';
import { Money, formatMoney } from '../../shared/money';
import { CYMBAL_TYPES, CymbalType, DefectType, Grade } from '../collection/collection.api';

export const AVAILABILITIES = labels({
  AVAILABLE_FOR_PURCHASE: 'Available to buy',
  RESERVED: 'Reserved',
  IN_COLLECTION_NOT_FOR_SALE: 'In the collection · Not for sale',
  SOLD: 'Sold',
});
export type Availability = keyof typeof AVAILABILITIES;

export interface ShopPrice extends Money {
  /** The same in the other currencies of the shop, with the day of the exchange rate. */
  converted?: (Money & { rateDate: string })[];
  /** What the owner has set, where another currency is shown. */
  set?: Money;
  rateDate?: string;
}

/** One cymbal as visitors see it. Where it is kept and what it cost never gets here. */
export interface Exhibit {
  id: string;
  manufacturer: string;
  productLine: string;
  model: string;
  type: CymbalType;
  diameterInches: number;
  grade: Grade | null;
  availability: Availability;
  /** The price of the listing, or else the selling price that the owner approved. */
  price: ShopPrice | null;
  /** 1 for the one that joined last. Only in the list. */
  recency: number | null;
  /** Whether there is a picture of the cymbal alone. */
  cutOut: boolean;
  photo: string | null;
}

/** Damage that the owner approved, so that buyers know it before they ask. */
export interface ShowroomDefect {
  type: DefectType;
  /** Where it is and how it looks. */
  description: string | null;
}

export interface ExhibitDetail {
  exhibit: Exhibit;
  alloy: string | null;
  weightGrams: number | null;
  productionYear: number | null;
  finish: string | null;
  backCutOut: boolean;
  photos: string[];
  description: string | null;
  offerUrl: string | null;
  /** Of the latest assessment, empty when there is none. */
  defects: ShowroomDefect[];
}

/** Null where the owner has not set it. */
export interface ShopContact {
  whatsapp: string | null;
  messenger: string | null;
}

export const nameOf = (one: Exhibit) => `${one.manufacturer} ${one.productLine} ${one.model}`;

export const inches = (size: number) => `${localNumber(size)}″`;

export const captionOf = (one: Exhibit) =>
  `${CYMBAL_TYPES[one.type]} · ${inches(one.diameterInches)}`;

/** Never an invented price. What is sold has none any more. */
export function priceOf(one: Exhibit): string | null {
  if (one.price) {
    const { amount, currency, set } = one.price;
    // Cents would make it look more exact than it is.
    return set
      ? `≈ ${formatMoney({ amount: Math.round(amount), currency }, true)}`
      : formatMoney(one.price);
  }
  return one.availability === 'SOLD' ? null : t('Ask for the price');
}

export const photoOf = (id: string, photo: string, small = false) =>
  `/api/showroom/cymbals/${id}/photos/${photo}${small ? '/small' : ''}`;

export const sideOf = (id: string, side: 'front' | 'back') => `/api/showroom/cymbals/${id}/${side}`;

/** The cymbal alone if possible, otherwise its photo. Never that of another one. */
export function pictureOf(one: Exhibit): string | null {
  return one.cutOut ? sideOf(one.id, 'front') : one.photo && photoOf(one.id, one.photo, true);
}

export const countOf = (cymbals: number) =>
  cymbals === 1 ? t('1 cymbal') : t('{0} cymbals', cymbals);
