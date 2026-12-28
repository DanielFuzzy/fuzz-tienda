import type jsQR from 'jsqr';

/** The part of a picture to read, and the size to read it at. */
export interface Area {
  x: number;
  y: number;
  side: { width: number; height: number };
  read: { width: number; height: number };
}

/** What a picture contains: a text, a code whose text can't be read, or no code. */
export type Reading = { text: string } | 'unreadable' | null;

/** The whole picture, reduced: finds a code anywhere, also a large one close to the camera. */
const MAX_WHOLE_SIDE = 800;
/** The centre in the camera's own detail: finds a small code, or one held further away. */
const MAX_CENTRE_SIDE = 1000;
/** A little more than the frame on the screen, which is 64% of the shorter side. */
const CENTRE_SHARE = 0.75;
const MAX_PHOTO_SIDE = 1600;

/** Where to look in a camera picture. The two ways take turns, so each picture stays quick. */
export function areaOfFrame(width: number, height: number, turn: number): Area {
  if (turn % 2) {
    return whole(width, height, MAX_WHOLE_SIDE);
  }
  const side = Math.round(Math.min(width, height) * CENTRE_SHARE);
  const read = Math.min(side, MAX_CENTRE_SIDE);
  return {
    x: Math.round((width - side) / 2),
    y: Math.round((height - side) / 2),
    side: { width: side, height: side },
    read: { width: read, height: read },
  };
}

export function areaOfPhoto(width: number, height: number): Area {
  return whole(width, height, MAX_PHOTO_SIDE);
}

export async function readCode(pixels: {
  data: Uint8ClampedArray;
  width: number;
  height: number;
}): Promise<Reading> {
  const found = (await loadDecoder())(pixels.data, pixels.width, pixels.height);
  if (!found) {
    return null;
  }
  // The decoder leaves the text empty when it isn't UTF-8, as in codes with accents from some makers.
  return found.data ? { text: found.data } : 'unreadable';
}

function whole(width: number, height: number, maxSide: number): Area {
  const scale = Math.min(1, maxSide / Math.max(width, height));
  return {
    x: 0,
    y: 0,
    side: { width, height },
    read: { width: Math.round(width * scale), height: Math.round(height * scale) },
  };
}

/** The decoder is only downloaded once someone scans. */
async function loadDecoder(): Promise<typeof jsQR> {
  return (await import('jsqr')).default;
}
