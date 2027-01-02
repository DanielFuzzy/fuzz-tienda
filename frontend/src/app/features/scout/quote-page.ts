import { Component, inject, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { TranslatePipe } from '../../shared/i18n/i18n';
import { CYMBAL_TYPES, CymbalType } from '../collection/collection.api';
import { expectedOf } from '../imports/imports.api';
import { QuoteSteps } from './quote-steps';
import { DescribedCymbal, Quote, ScoutApi } from './scout.api';

const number = (value: string) => (value.trim() === '' ? null : Number(value));
const words = (value: string) => (value.trim() === '' ? null : value.trim());

/** The example of issue #138, so that the page opens with a whole calculation to check. */
export const EXAMPLE: DescribedCymbal = {
  price: 200,
  currency: 'USD',
  shipping: 25,
  auction: false,
  itemCountry: 'US',
  brand: 'Zildjian',
  model: 'A Custom',
  type: 'RIDE',
  diameterInches: 20,
  grams: null,
  boxLength: 55,
  boxWidth: 55,
  boxHeight: 8,
  madeIn: 'US',
};

/**
 * What any cymbal costs delivered in Mexico through Estafeta, described by hand, such as one seen
 * on a site that Gear Scout doesn't search. The same rules as for a find, and nothing is stored.
 */
@Component({
  selector: 'cv-quote-page',
  imports: [QuoteSteps, RouterLink, TranslatePipe],
  templateUrl: './quote-page.html',
  styleUrl: './find-page.scss',
})
export class QuotePage {
  private readonly api = inject(ScoutApi);
  private readonly router = inject(Router);

  protected readonly types = (Object.keys(CYMBAL_TYPES) as CymbalType[])
    .filter((type) => type !== 'OTHER')
    .map((type) => ({ type, name: () => CYMBAL_TYPES[type] }));
  protected readonly input = signal<DescribedCymbal>(EXAMPLE);
  protected readonly quote = signal<Quote | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  constructor() {
    void this.work(EXAMPLE);
  }

  /** To a purchase that begins with these amounts. */
  protected follow(quote: Quote): void {
    void this.router.navigate(['/imports/new'], { state: { expected: expectedOf(quote) } });
  }

  protected send(form: HTMLFormElement): void {
    const field = (name: string) =>
      (form.elements.namedItem(name) as HTMLInputElement | HTMLSelectElement).value;
    const auction = (form.elements.namedItem('auction') as HTMLInputElement).checked;
    const cymbal: DescribedCymbal = {
      price: number(field('price')),
      currency: field('currency'),
      shipping: number(field('shipping')),
      auction,
      itemCountry: words(field('itemCountry'))?.toUpperCase() ?? null,
      brand: words(field('brand')),
      model: words(field('model')),
      type: (field('type') || null) as CymbalType | null,
      diameterInches: number(field('diameter')),
      grams: number(field('grams')),
      boxLength: number(field('boxLength')),
      boxWidth: number(field('boxWidth')),
      boxHeight: number(field('boxHeight')),
      madeIn: words(field('madeIn'))?.toUpperCase() ?? null,
    };
    this.input.set(cymbal);
    void this.work(cymbal);
  }

  private async work(cymbal: DescribedCymbal): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      this.quote.set(await this.api.quote(cymbal));
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
    }
  }
}
