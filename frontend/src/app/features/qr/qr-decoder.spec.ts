import { Area, areaOfFrame, areaOfPhoto, readCode } from './qr-decoder';

/** Drawn by ZXing, as the backend does it, at level Q. Each row is a hexadecimal number. */
const CODES = {
  /** Like the stickers that were printed elsewhere. */
  'FT-0123456789ABCDEF': {
    size: 25,
    rows: '1fc1e7f 1052e41 1744c5d 175265d 1750a5d 1043c41 1fd557f 10400 bd0fda 1cb64b0 125840d 1f806e6 369d2c 151f895 1c4a7a1 17195c9 15f6ff8 15d1e 1fc1f5e 105e31b 17521f4 175d601 174de9b 105867a 1fc695b',
  },
  /** Like a label of the vault on its address at Railway. */
  'https://cymbal-vault-production.up.railway.app/q/0123456789abcdef': {
    size: 41,
    rows: '1fc37a8257f 104e1e81b41 1754506b85d 174cb94695d 175fbef745d 105be238e41 1fd5555557f d8aa0e00 95de976bb4 c0e92ff05b 11cf0eb6dc3 12355167bb8 171e551982 78b1c48c75 18e1a00a5f1 1c2757d3d21 2e5aa25a29 bbcb7fa8f3 15665373421 7b5fc7702b 1c4eb19c383 19c8d62c79 84e20a7901 a37c4c4da1 1ad95242ba0 1aa3afebd77 18e8ef739c3 b99121f2a a4aa9849a2 168e4ddd471 d39db98a9 861824da9 1f717ec7ff0 171032515 1fc0a9eeb5d 10436878f19 175c8d0a7fa 1747012f928 1748dc6ec89 10558b10f6b 1fc59e3293a',
  },
};
/** "Platillo número 7", but stored as ISO 8859-1 without saying so, as some makers do. */
const OLD_ACCENT = {
  size: 25,
  rows: '1fc0a7f 105f941 175125d 174575d 174a65d 1049941 1fd557f f000 ec3906 1906c28 16e4958 141e26c 1872496 f38f5b d51556 178cc31 35d9f6 15f12 1fc1153 1057718 17421f0 1752cd7 17596f2 10518ec 1fcc0ff',
};

interface Code {
  size: number;
  rows: string;
}
interface Print {
  /** Camera pixels for one module of the code. */
  pixels: number;
  /** In degrees. */
  turned?: number;
  /** The part of the width that a logo covers in the middle. */
  logo?: number;
  dark?: number;
}

/** A photo of a printed code on a grey surface: soft, turned, and with the grain of a camera. */
function photo(code: Code, { pixels, turned = 5, logo = 0, dark = 30 }: Print) {
  const rows = code.rows.split(' ').map((row) => parseInt(row, 16));
  const shade = (x: number, y: number): number => {
    if (Math.max(-x, -y, x - code.size, y - code.size) > 4) return 110;
    const outside = x < 0 || y < 0 || x >= code.size || y >= code.size;
    const middle = Math.max(Math.abs(x - code.size / 2), Math.abs(y - code.size / 2));
    if (outside || middle < (logo * code.size) / 2) return 225;
    // Rows are longer than the 32 bits that the bitwise operators can take.
    const bit = Math.floor(rows[Math.floor(y)] / 2 ** (code.size - 1 - Math.floor(x))) % 2;
    return bit ? dark : 225;
  };
  const side = Math.ceil((code.size + 14) * pixels);
  const angle = (turned * Math.PI) / 180;
  const data = new Uint8ClampedArray(side * side * 4).fill(255);
  let seed = 7;
  for (let row = 0; row < side; row++) {
    for (let column = 0; column < side; column++) {
      let sum = 0;
      // Averaging over a little more than one pixel makes the edges soft.
      for (let i = 0; i < 16; i++) {
        const x = (column + ((i % 4) - 1.5) * 0.45 - side / 2) / pixels;
        const y = (row + (Math.floor(i / 4) - 1.5) * 0.45 - side / 2) / pixels;
        sum += shade(
          x * Math.cos(angle) + y * Math.sin(angle) + code.size / 2,
          y * Math.cos(angle) - x * Math.sin(angle) + code.size / 2,
        );
      }
      seed = (seed * 16807) % 2147483647;
      const at = (row * side + column) * 4;
      data.fill(sum / 16 + (seed / 2147483647 - 0.5) * 8, at, at + 3);
    }
  }
  return { data, width: side, height: side };
}

describe('reading a code with the decoder of the scanner', () => {
  describe.each(Object.entries(CODES))('%s', (text, code) => {
    it.each<[string, Print]>([
      ['small in the picture', { pixels: 3.5 }],
      ['close to the camera', { pixels: 8 }],
      ['turned', { pixels: 5, turned: 30 }],
      ['with a logo of 20%% in the middle', { pixels: 5, logo: 0.2 }],
      ['in dark grey instead of black', { pixels: 5, dark: 100 }],
    ])('keeps the exact text when it is %s', async (_, print) => {
      expect(await readCode(photo(code, print))).toEqual({ text });
    });
  });

  it('tells a code without readable text from no code', async () => {
    expect(await readCode(photo(OLD_ACCENT, { pixels: 6 }))).toBe('unreadable');
    const nothing = new Uint8ClampedArray(100 * 100 * 4).fill(200);
    expect(await readCode({ data: nothing, width: 100, height: 100 })).toBeNull();
  });
});

describe('where the scanner looks', () => {
  const detail = (area: Area) => area.read.width / area.side.width;

  it('takes turns between the centre in full detail and the whole picture', () => {
    const centre = areaOfFrame(1920, 1080, 0);
    expect(centre).toEqual({
      x: 555,
      y: 135,
      side: { width: 810, height: 810 },
      read: { width: 810, height: 810 },
    });
    expect(areaOfFrame(1920, 1080, 1)).toEqual({
      x: 0,
      y: 0,
      side: { width: 1920, height: 1080 },
      read: { width: 800, height: 450 },
    });
    expect(areaOfFrame(1920, 1080, 2)).toEqual(centre);
  });

  it('covers the frame on the screen, upright or not, and never enlarges', () => {
    for (const [width, height] of [
      [1080, 1920],
      [1920, 1920],
      [640, 480],
    ]) {
      const area = areaOfFrame(width, height, 0);
      expect(area.side.width).toBeGreaterThan(Math.min(width, height) * 0.64);
      expect(area.x + area.side.width).toBeLessThanOrEqual(width);
      expect(area.y + area.side.height).toBeLessThanOrEqual(height);
      expect(area.read.width).toBeLessThanOrEqual(1000);
      expect(detail(area)).toBeLessThanOrEqual(1);
    }
  });

  it('reduces only large photos', () => {
    expect(areaOfPhoto(4000, 3000).read).toEqual({ width: 1600, height: 1200 });
    expect(areaOfPhoto(900, 600).read).toEqual({ width: 900, height: 600 });
  });
});
