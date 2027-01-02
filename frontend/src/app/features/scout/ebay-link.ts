import { Category, Condition, Criteria } from './scout.api';

/** What the address of a search on eBay's website says, in the words of Gear Scout. */
export interface EbayLink {
  name: string;
  marketplace: string;
  settings: Record<string, string>;
  criteria: Pick<
    Criteria,
    | 'category'
    | 'keywords'
    | 'brand'
    | 'minCondition'
    | 'minPrice'
    | 'maxPrice'
    | 'currency'
    | 'itemCountry'
    | 'buyingFormats'
    | 'leftOut'
  >;
  /** Filters of the link that a search here can't have, as they are written in the link. */
  left: string[];
}

const SITES: Record<string, { id: string; currency: string; country: string }> = {
  'ebay.com': { id: 'EBAY_US', currency: 'USD', country: 'US' },
  'ebay.ca': { id: 'EBAY_CA', currency: 'CAD', country: 'CA' },
  'ebay.co.uk': { id: 'EBAY_GB', currency: 'GBP', country: 'GB' },
  'ebay.de': { id: 'EBAY_DE', currency: 'EUR', country: 'DE' },
  'ebay.com.au': { id: 'EBAY_AU', currency: 'AUD', country: 'AU' },
};

/** Said in the search itself. Otherwise the kind stays open, because its word is searched too. */
const KINDS: [RegExp, Category][] = [
  [/\bcymbals?\b/i, 'CYMBALS'],
  [/\bdrums?\b/i, 'DRUMS'],
  [/\bpercussion\b/i, 'PERCUSSION'],
  [/\belectric guitars?\b/i, 'ELECTRIC_GUITARS'],
  [/\bacoustic guitars?\b/i, 'ACOUSTIC_GUITARS'],
  [/\bbass guitars?\b/i, 'BASSES'],
  [/\beffects pedals?\b/i, 'PEDALS'],
  [/\bamplifiers?\b/i, 'AMPLIFIERS'],
  [/\bmicrophones?\b/i, 'MICROPHONES'],
  [/\baudio interfaces?\b/i, 'AUDIO_INTERFACES'],
  [/\bstudio monitors?\b/i, 'STUDIO_MONITORS'],
  [/\bkeyboards?\b/i, 'KEYBOARDS'],
  [/\bsynthesizers?\b/i, 'SYNTHESIZERS'],
];

/** How the page looks and how the visitor got there. None of it narrows a search. */
const NO_FILTER =
  /^(_from|_trksid|_trkparms|_odkw|_osacat|_fsrp|_blrs|_sop|_ipg|_pgn|_dmd|_dcat|_oac|_sadis|_ssn_opt|rt|_nkw|_sacat|hash|amdata|epid|campid|mk\w+|toolid|customid|siteid|norover)$/i;

const CONDITIONS: Record<string, Condition> = {
  '3': 'NEW',
  '1000': 'NEW',
  '1000|1500': 'OPEN_BOX',
};

function price(value: string): number | null {
  const amount = Number(value.replace(/,/g, ''));
  return Number.isFinite(amount) && amount >= 0 ? amount : null;
}

/** Null when it isn't a search on one of eBay's sites known here. Nothing is ever fetched. */
export function readEbayLink(address: string): EbayLink | null {
  let url: URL;
  try {
    url = new URL(
      /^https?:\/\//i.test(address.trim()) ? address.trim() : `https://${address.trim()}`,
    );
  } catch {
    return null;
  }
  const site = SITES[url.hostname.toLowerCase().replace(/^(www|m)\./, '')];
  if (!site || !url.pathname.startsWith('/sch/')) {
    return null;
  }

  const left: string[] = [];
  const words: string[] = [];
  const unwanted: string[] = [];
  for (const word of (url.searchParams.get('_nkw') ?? '').split(/\s+/).filter(Boolean)) {
    if (/^-[\p{L}\p{N}][^,()"]*$/u.test(word) && word.length <= 41) {
      unwanted.push(word.slice(1));
    } else {
      (word.startsWith('-') ? left : words).push(word);
    }
  }
  const keywords = words.join(' ') || null;
  const criteria: EbayLink['criteria'] = {
    category: KINDS.find(([said]) => said.test(keywords ?? ''))?.[1] ?? 'OTHER',
    keywords,
    brand: null,
    leftOut: unwanted,
    minCondition: null,
    minPrice: null,
    maxPrice: null,
    currency: site.currency,
    itemCountry: null,
    buyingFormats: [],
  };
  const settings: Record<string, string> = {};
  const number =
    url.searchParams.get('_sacat') || /^\/sch\/(?:[^/]+\/)?(\d+)\//.exec(url.pathname)?.[1];
  if (number && /^[1-9]\d{0,9}$/.test(number)) {
    settings['categoryId'] = number;
  }

  for (const [key, value] of url.searchParams) {
    if (!value || NO_FILTER.test(key)) {
      continue;
    }
    const on = value === '1';
    let understood = value === '0';
    if (key === '_udlo' || key === '_udhi') {
      const amount = price(value);
      criteria[key === '_udlo' ? 'minPrice' : 'maxPrice'] = amount;
      understood = amount !== null;
    } else if (key === 'LH_BIN' && on) {
      criteria.buyingFormats.push('FIXED_PRICE');
      understood = true;
    } else if (key === 'LH_Auction' && on) {
      criteria.buyingFormats.push('AUCTION');
      understood = true;
    } else if (key === 'LH_BO' && on) {
      criteria.buyingFormats.push('BEST_OFFER');
      understood = true;
    } else if (key === 'LH_ItemCondition' && CONDITIONS[value]) {
      criteria.minCondition = CONDITIONS[value];
      understood = true;
    } else if (key === 'LH_PrefLoc' && on) {
      criteria.itemCountry = site.country;
      understood = true;
    } else if (key === 'LH_PrefLoc' && value === '2') {
      settings['region'] = 'WORLDWIDE';
      understood = true;
    } else if (key === 'LH_PrefLoc' && value === '3' && ['US', 'CA'].includes(site.country)) {
      settings['region'] = 'NORTH_AMERICA';
      understood = true;
    } else if (key === 'Brand' && !/[|%]/.test(value) && value.length <= 80) {
      // Both are searched as words, and once is enough.
      if (!keywords?.toLowerCase().includes(value.toLowerCase())) {
        criteria.brand = value;
      }
      understood = true;
    }
    if (!understood) {
      left.push(`${key}=${value}`.slice(0, 80));
    }
  }
  if (!criteria.keywords && !criteria.brand) {
    return null;
  }
  const said = [criteria.brand, criteria.keywords].filter(Boolean).join(' ');
  const limit = criteria.maxPrice === null ? '' : ` ≤ ${criteria.maxPrice} ${site.currency}`;
  return { name: said.slice(0, 90) + limit, marketplace: site.id, settings, criteria, left };
}
