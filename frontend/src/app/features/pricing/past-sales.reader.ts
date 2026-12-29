import { CymbalModel, CymbalType } from '../collection/collection.api';

/** What the owner should look at before approving. */
export type Doubt = 'DATE_GUESSED' | 'DATE_IMPOSSIBLE' | 'SOLD_BEFORE_BOUGHT' | 'MODEL_GUESSED';

/** A row of the owner's list, as far as it could be read. Null is unknown. */
export interface ReadSale {
  /** Tells this row from every other one, also when the list is pasted again. */
  key: string;
  title: string;
  brand: string | null;
  line: string | null;
  model: string | null;
  type: CymbalType | null;
  inches: number | null;
  soldOn: string | null;
  price: number | null;
  boughtOn: string | null;
  paid: number | null;
  doubts: Doubt[];
}

export interface ReadList {
  sales: ReadSale[];
  /** Cymbals without a day or an amount of a sale. */
  unsold: string[];
  /** Other instruments, stands and rows that say nothing of a cymbal. */
  others: string[];
}

type Order = 'MONTH_FIRST' | 'DAY_FIRST';
type Column = 'title' | 'bought' | 'sold' | 'paid' | 'price';
type Cells = Partial<Record<Column, string>>;

const COLUMNS: Column[] = ['title', 'bought', 'sold', 'paid', 'price'];
const NOTHING = /^(none|null|unko?w?no?w?n|n\/?a|-|)$/i;
const DATE = /^\d{1,2}[/-](\d{1,2}|[a-z]{3,})[/-]\d{2,4}$|^\d{4}-\d{2}-\d{2}$/i;
const MONTHS = ['jan', 'feb', 'mar', 'apr', 'may', 'jun', 'jul', 'aug', 'sep', 'oct', 'nov', 'dec'];
const MESES = ['ene', 'feb', 'mar', 'abr', 'may', 'jun', 'jul', 'ago', 'sep', 'oct', 'nov', 'dic'];

const NO_CYMBAL =
  /\b(atril|pedal|banco|tarola|bateria|bajo|guitarra|tom|bombo|stand|snare|drum|drumset|bass|throne|kit)\b/;
const TYPES: [RegExp, CymbalType, string][] = [
  [/\bcrash[ /-]*ride\b/, 'CRASH_RIDE', 'Crash Ride'],
  [/\bhi[ -]*hats?\b/, 'HI_HAT', 'Hi-Hat'],
  [/\bchina\b/, 'CHINA', 'China'],
  [/\bsplash\b/, 'SPLASH', 'Splash'],
  [/\bcrash\b/, 'CRASH', 'Crash'],
  [/\bride\b/, 'RIDE', 'Ride'],
  [/\bozone\b/, 'EFFECTS', 'Ozone'],
  [/\bgong\b/, 'GONG', 'Gong'],
];
/** Lines that say whose they are. The longer name comes first. */
const LINES: [RegExp, string, string][] = [
  [/\bplanet z\b/, 'Zildjian', 'Planet Z'],
  [/\bzbt\b/, 'Zildjian', 'ZBT'],
  [/\bzxt\b/, 'Zildjian', 'ZXT'],
  [/\bz custom\b/, 'Zildjian', 'Z Custom'],
  [/\ba custom\b/, 'Zildjian', 'A Custom'],
  [/\bk custom\b/, 'Zildjian', 'K Custom'],
  [/\bavedis\b/, 'Zildjian', 'Avedis'],
  [/\bsci?mi?tar\b/, 'Zildjian', 'Scimitar'],
  [/\bb8 ?x\b/, 'Sabian', 'B8X'],
  [/\bb8 pro\b/, 'Sabian', 'B8 Pro'],
  [/\bb8\b/, 'Sabian', 'B8'],
  [/\bsbr\b/, 'Sabian', 'SBR'],
  [/\bhcs\b/, 'Meinl', 'HCS'],
];
const BRANDS: [RegExp, string][] = [
  [/\bzil[a-z]*\b/, 'Zildjian'],
  [/\bsabian\b/, 'Sabian'],
  [/\bpaiste\b/, 'Paiste'],
  [/\bmeinl\b/, 'Meinl'],
  [/\bpearl\b/, 'Pearl'],
  [/\bpower ?b(eat)?\b/, 'PowerBeat'],
];
const KINDS = /\b(thin|medium|heavy|rock|dark|sweet|new|fast)\b/g;

/**
 * Reads rows copied from a spreadsheet: name, bought on, sold on, paid and sold for, or in the order
 * of the headings. It only reads what is there, and says where it had to guess.
 */
export function readSales(text: string, today: string): ReadList {
  const lines = text.split(/\r?\n/).filter((line) => line.trim());
  const order = headings(split(lines[0] ?? ''));
  const seen = new Map<string, number>();
  const rows = (order ? lines.slice(1) : lines).map((line) => {
    const parts = split(line);
    const row = parts.filter(Boolean).join('|').slice(0, 450);
    const times = (seen.get(row) ?? 0) + 1;
    seen.set(row, times);
    return { key: `${row}#${times}`, cells: assign(parts, order ?? COLUMNS) };
  });

  // A day like 4/5/2024 can be read in two ways. The nearest day that can't decides.
  const known = rows.flatMap(({ cells }, at) =>
    [cells.sold, cells.bought].flatMap((each) => {
      const found = readings(each ?? '', today);
      return found.size === 1 && [...found.keys()][0] !== 'ONLY'
        ? { at, order: [...found.keys()][0] as Order }
        : [];
    }),
  );
  const usual = (at: number): Order =>
    known.reduce<{ at: number; order: Order } | null>(
      (best, each) => (!best || Math.abs(each.at - at) < Math.abs(best.at - at) ? each : best),
      null,
    )?.order ?? 'DAY_FIRST';

  const list: ReadList = { sales: [], unsold: [], others: [] };
  rows.forEach(({ key, cells }, at) => {
    const title = cells.title ?? '';
    const cymbal = describe(title);
    const price = amount(cells.price);
    if (!cymbal) {
      list.others.push(title);
    } else if (price === null || NOTHING.test(cells.sold ?? '')) {
      list.unsold.push(title);
    } else {
      const { doubts, ...days } = pickDays(cells, usual(at), today);
      list.sales.push({
        key,
        title: title.slice(0, 300),
        ...cymbal,
        ...days,
        price,
        paid: amount(cells.paid),
        doubts: cymbal.brand && cymbal.line ? doubts : [...doubts, 'MODEL_GUESSED'],
      });
    }
  });
  return list;
}

/** The name in the catalog, when only the way of writing it differs. */
export function asInCatalog(sale: ReadSale, models: readonly CymbalModel[]): ReadSale {
  const same = (one: string | null, other: string) => plain(one) === plain(other);
  const found = models.find(
    (each) =>
      each.type === sale.type &&
      each.diameterInches === sale.inches &&
      same(sale.brand, each.manufacturerName) &&
      same(sale.line, each.productLine) &&
      same(sale.model, each.name),
  );
  return found
    ? { ...sale, brand: found.manufacturerName, line: found.productLine, model: found.name }
    : sale;
}

function plain(name: string | null): string {
  return (name ?? '')
    .toLowerCase()
    .replace(/[^a-z0-9]/g, '')
    .replace(/s$/, '');
}

function split(line: string): string[] {
  return line.split(line.includes('\t') ? '\t' : / {2,}/).map((each) => each.trim());
}

function headings(cells: string[]): Column[] | null {
  const found = cells.filter(Boolean).map((cell, at): Column | null => {
    const name = cell.toLowerCase();
    const day = /date|fecha|day|d[ií]a/.test(name);
    if (/sell|sold|sale|vent|vend/.test(name)) {
      return day ? 'sold' : 'price';
    }
    if (/buy|bought|purchase|paid|compr|pag/.test(name)) {
      return day ? 'bought' : 'paid';
    }
    return at === 0 ? 'title' : null;
  });
  return found.includes('sold') && found.includes('price') ? (found as Column[]) : null;
}

/** Copied from a chat, an empty cell is lost, so days and amounts are told apart by their look. */
function assign(parts: string[], order: Column[]): Cells {
  const cells =
    parts.some((each) => !each) && parts.length !== order.length ? parts.filter(Boolean) : parts;
  if (cells.length === order.length) {
    return Object.fromEntries(order.map((column, at) => [column, cells[at]]));
  }
  const [title, ...rest] = cells.filter(Boolean);
  const days = rest.filter((each) => NOTHING.test(each) || DATE.test(each));
  const amounts = rest.filter((each) => /^[$]?[\d.,]+[$]?$/.test(each));
  const [bought, sold] = days;
  const [paid, price] = amounts.length > 1 ? amounts : [undefined, amounts[0]];
  return { title, bought, sold, paid, price };
}

/** Nothing was paid for nothing, so zero means that it is not known. */
function amount(cell: string | undefined): number | null {
  const digits = (cell ?? '').replace(/[$,\s]|mxn|usd/gi, '');
  return /^\d+(\.\d+)?$/.test(digits) && +digits > 0 ? +digits : null;
}

/** Every day the text can mean, up to today. */
function readings(cell: string, today: string): Map<Order | 'ONLY', string> {
  const found = new Map<Order | 'ONLY', string>();
  const add = (order: Order | 'ONLY', year: number, month: number, day: number) => {
    const iso = `${year}-${String(month).padStart(2, '0')}-${String(day).padStart(2, '0')}`;
    const real = new Date(`${iso}T00:00:00Z`);
    const exists = !Number.isNaN(real.getTime()) && real.toISOString().startsWith(iso);
    if (exists && year >= 1950 && iso <= today && ![...found.values()].includes(iso)) {
      found.set(order, iso);
    }
  };
  const [one, two, three] = cell.trim().split(/[/-]/);
  if (/^\d{4}-/.test(cell.trim())) {
    add('ONLY', +one, +two, +three);
  } else if (three) {
    const year = three.length === 2 ? 2000 + +three : +three;
    if (/^\d+$/.test(two)) {
      add('MONTH_FIRST', year, +one, +two);
      add('DAY_FIRST', year, +two, +one);
      if (one === two && found.size === 1) {
        return new Map([['ONLY', [...found.values()][0]]]);
      }
    } else {
      const name = two.toLowerCase().slice(0, 3);
      add('ONLY', year, Math.max(MONTHS.indexOf(name), MESES.indexOf(name)) + 1, +one);
    }
  }
  return found;
}

function pickDays(
  cells: Cells,
  usual: Order,
  today: string,
): Pick<ReadSale, 'soldOn' | 'boughtOn' | 'doubts'> {
  const doubts = new Set<Doubt>();
  const ways = (cell = '') => {
    const found = readings(cell, today);
    if (!found.size && !NOTHING.test(cell)) {
      doubts.add('DATE_IMPOSSIBLE');
    }
    if (found.size > 1) {
      doubts.add('DATE_GUESSED');
    }
    // The usual way first.
    return [...found].sort(([a], [b]) => +(b === usual) - +(a === usual)).map(([, day]) => day);
  };
  const sold = ways(cells.sold);
  const bought = ways(cells.bought);
  if (!sold.length || !bought.length) {
    return { soldOn: sold[0] ?? null, boughtOn: bought[0] ?? null, doubts: [...doubts] };
  }
  for (const soldOn of sold) {
    const boughtOn = bought.find((each) => each <= soldOn);
    if (boughtOn) {
      return { soldOn, boughtOn, doubts: [...doubts] };
    }
  }
  return { soldOn: sold[0], boughtOn: null, doubts: [...doubts, 'SOLD_BEFORE_BOUGHT'] };
}

function describe(
  title: string,
): Pick<ReadSale, 'brand' | 'line' | 'model' | 'type' | 'inches'> | null {
  const name = title
    .toLowerCase()
    .normalize('NFD')
    .replace(/[\u0300-\u036f"″”]/g, '')
    .replace(/rockcrash/, 'rock crash');
  const kind = TYPES.find(([look]) => look.test(name));
  if (!kind || NO_CYMBAL.test(name)) {
    return null;
  }
  const [, type, label] = kind;
  const line = LINES.find(([look]) => look.test(name));
  const brand = line?.[1] ?? BRANDS.find(([look]) => look.test(name))?.[1] ?? null;
  // Zildjian has lines that are only a letter.
  const letter = brand === 'Zildjian' ? /\b([aksi])\b/.exec(name)?.[1].toUpperCase() : undefined;
  const inches = (name.match(/\b\d{1,2}\b/g) ?? [])
    .map(Number)
    .find((each) => each > 5 && each < 27);
  const kinds = [...new Set(name.match(KINDS) ?? [])].map(
    (word) => word[0].toUpperCase() + word.slice(1),
  );
  return {
    brand,
    line: line?.[2] ?? letter ?? null,
    model: [...kinds, label].join(' '),
    type,
    inches: inches ?? null,
  };
}
