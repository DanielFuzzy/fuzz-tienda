import { readEbayLink } from './ebay-link';

describe('readEbayLink', () => {
  it('takes over every filter of a search', () => {
    const read = readEbayLink(
      'https://www.ebay.com/sch/i.html?_from=R40&_nkw=cymbal&_sacat=0&_udhi=850&LH_PrefLoc=3&rt=nc&LH_BIN=1',
    )!;
    expect(read).toEqual({
      name: 'cymbal ≤ 850 USD',
      marketplace: 'EBAY_US',
      settings: { region: 'NORTH_AMERICA' },
      criteria: {
        category: 'CYMBALS',
        keywords: 'cymbal',
        leftOut: [],
        brand: null,
        minCondition: null,
        minPrice: null,
        maxPrice: 850,
        currency: 'USD',
        itemCountry: null,
        buyingFormats: ['FIXED_PRICE'],
      },
      left: [],
    });
  });

  it('knows the site, the category and the home country', () => {
    const read = readEbayLink(
      'ebay.co.uk/sch/41467/i.html?_nkw=paiste+2002&Brand=Paiste&_udlo=1,000&LH_PrefLoc=1&LH_Auction=1&LH_BO=1&LH_ItemCondition=1000%7C1500',
    )!;
    expect(read.marketplace).toBe('EBAY_GB');
    expect(read.settings).toEqual({ categoryId: '41467' });
    expect(read.criteria).toMatchObject({
      category: 'OTHER',
      brand: null,
      minPrice: 1000,
      currency: 'GBP',
      itemCountry: 'GB',
      minCondition: 'OPEN_BOX',
      buyingFormats: ['AUCTION', 'BEST_OFFER'],
    });
  });

  it('says what it could not take over', () => {
    const read = readEbayLink(
      'https://www.ebay.com/sch/i.html?_nkw=ride+-broken+-(a,b)&LH_ItemCondition=3000&LH_Sold=1&Size=20',
    )!;
    expect(read.criteria.keywords).toBe('ride');
    expect(read.criteria.leftOut).toEqual(['broken']);
    expect(read.left).toEqual(['-(a,b)', 'LH_ItemCondition=3000', 'LH_Sold=1', 'Size=20']);
  });

  it('refuses everything else', () => {
    for (const other of [
      '',
      'cymbal',
      'https://www.ebay.com/itm/123',
      'https://www.ebay.fr/sch/i.html?_nkw=cymbale',
      'https://ebay.com.example.org/sch/i.html?_nkw=cymbal',
      'https://www.ebay.com/sch/i.html?_sacat=0',
    ]) {
      expect(readEbayLink(other)).toBeNull();
    }
  });
});
