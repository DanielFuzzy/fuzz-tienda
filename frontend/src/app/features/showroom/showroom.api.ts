import { Injectable, computed, signal } from '@angular/core';
import { labels, language, localNumber, t } from '../../shared/i18n/i18n';
import { Money } from '../../shared/money';
import { CYMBAL_TYPES, CymbalType, Grade } from '../collection/collection.api';

/** The name visitors see. The application of the owner has its own. */
export const SHOP_NAME = 'Fuse Tienda';

export const AVAILABILITIES = labels({
  AVAILABLE_FOR_PURCHASE: 'Available to buy',
  RESERVED: 'Reserved',
  IN_COLLECTION_NOT_FOR_SALE: 'In the collection · Not for sale',
});
export type Availability = keyof typeof AVAILABILITIES;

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
  price: Money | null;
  /** Offered, but still on its way to the owner. */
  onItsWay: boolean;
  expectedBy: string | null;
  /** Whether there is a picture of the cymbal alone. */
  cutOut: boolean;
  photo: string | null;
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
}

export const nameOf = (one: Exhibit) => `${one.manufacturer} ${one.productLine} ${one.model}`;

export const captionOf = (one: Exhibit) =>
  `${CYMBAL_TYPES[one.type]} · ${localNumber(one.diameterInches)}″`;

export const photoOf = (id: string, photo: string, small = false) =>
  `/api/showroom/cymbals/${id}/photos/${photo}${small ? '/small' : ''}`;

export const sideOf = (id: string, side: 'front' | 'back') => `/api/showroom/cymbals/${id}/${side}`;

/** The cymbal alone if possible, otherwise its photo. Never that of another one. */
export function pictureOf(one: Exhibit): string | null {
  return one.cutOut ? sideOf(one.id, 'front') : one.photo && photoOf(one.id, one.photo, true);
}

export type Order = 'NAME' | 'LARGEST' | 'SMALLEST' | 'AVAILABLE';

const NOTHING = { text: '', brand: '', type: '', inches: '', grade: '', availability: '' };
export type Wishes = typeof NOTHING;

const plain = (text: string) =>
  text
    .normalize('NFD')
    .replace(/\p{Diacritic}/gu, '')
    .toLowerCase();

export function search(all: readonly Exhibit[], wishes: Wishes, order: Order): Exhibit[] {
  const words = plain(wishes.text).split(/\s+/).filter(Boolean);
  const found = all.filter((one) => {
    const about = plain(
      `${nameOf(one)} ${CYMBAL_TYPES[one.type]} ${one.diameterInches} ${localNumber(one.diameterInches)}`,
    );
    return (
      words.every((word) => about.includes(word.replace(/["″”]$/, ''))) &&
      (!wishes.brand || one.manufacturer === wishes.brand) &&
      (!wishes.type || one.type === wishes.type) &&
      (!wishes.inches || one.diameterInches === +wishes.inches) &&
      (!wishes.grade || one.grade === wishes.grade) &&
      (!wishes.availability || one.availability === wishes.availability)
    );
  });
  const rank = (one: Exhibit) => Object.keys(AVAILABILITIES).indexOf(one.availability);
  const compare: Record<Order, (a: Exhibit, b: Exhibit) => number> = {
    NAME: () => 0,
    LARGEST: (a, b) => b.diameterInches - a.diameterInches,
    SMALLEST: (a, b) => a.diameterInches - b.diameterInches,
    AVAILABLE: (a, b) => rank(a) - rank(b),
  };
  return found.sort(
    (a, b) => compare[order](a, b) || nameOf(a).localeCompare(nameOf(b), language()),
  );
}

/** What a visitor has chosen. Kept here, so that it is still there after looking at a cymbal. */
@Injectable({ providedIn: 'root' })
export class ShowroomVisit {
  readonly wishes = signal<Wishes>(NOTHING);
  readonly order = signal<Order>('NAME');
  readonly brand = signal<string | null>(null);
  readonly cymbal = signal<string | null>(null);
  readonly page = signal(0);
  readonly wishing = computed(() => Object.values(this.wishes()).some(Boolean));

  wish(change: Partial<Wishes>): void {
    this.wishes.update((before) => ({ ...before, ...change }));
    this.page.set(0);
  }

  clear(): void {
    this.wish(NOTHING);
  }
}

/** Says when something that is on its way can be expected. */
export function describeArrival(one: Exhibit, date: string): string {
  return one.expectedBy ? t('On its way, expected by {0}', date) : t('On its way');
}
