import { Figure, GiftPlacement, drawnFigure } from '../gifts/gift-figures';

/** A gift that can be found right now. How many are left is not public. */
export interface Gift {
  id: string;
  name: string;
  description: string | null;
  figure: Figure;
  placement: GiftPlacement;
  /** What this visitor has found already. */
  claim: GiftClaim | null;
}

export interface GiftClaim {
  /** For the message to the shop. */
  code: string;
  /** Null once the shop has confirmed it. It then no longer ends. */
  heldUntil: string | null;
}

/** A gift as the display case draws it. */
export interface LyingGift {
  id: string;
  placement: GiftPlacement;
  picture: string;
}

export const GIFTS = '/api/showroom/gifts';

export const giftPicture = (gift: Gift) =>
  drawnFigure(gift.figure) ?? `${GIFTS}/${gift.id}/picture`;
