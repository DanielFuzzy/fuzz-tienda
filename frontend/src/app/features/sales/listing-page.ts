import { httpResource } from '@angular/common/http';
import { Typed, protectUnsaved } from '../../shared/unsaved';
import { Component, computed, inject, input, linkedSignal, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { Messages } from '../../shared/messages';
import { LocalDatePipe, TranslatePipe, t } from '../../shared/i18n/i18n';
import { Money, formatMoney, inBoth } from '../../shared/money';
import { reloadWithCurrency } from '../../shared/reporting-currency';
import { CurrencySelect } from '../acquisitions/currency-select';
import { DEFECTS, options } from '../collection/collection.api';
import { describeWait } from '../deliveries/deliveries.api';
import { MediaItem } from '../media/media.api';
import { MarketSuggestions, advisedPrice } from '../pricing/pricing.api';
import { SaleForm } from './sale-form';
import {
  LISTING_STATUSES,
  LONGEST_TITLE,
  Listing,
  ListingContent,
  ListingDetail,
  ListingStatus,
  MOST_PHOTOS,
  REPORTS,
  SALE_CONDITIONS,
  SaleCondition,
  SaleInput,
  SalesApi,
  askingPrice,
} from './sales.api';

/** What the owner types. The price is text until it is saved. */
interface Draft extends Omit<ListingContent, 'price'> {
  amount: string;
  currency: string;
}

/** One listing: written here, approved here, and followed until it is sold. */
@Component({
  selector: 'cv-listing-page',
  imports: [Typed, CurrencySelect, LocalDatePipe, RouterLink, SaleForm, TranslatePipe],
  templateUrl: './listing-page.html',
  styleUrl: './listing-page.scss',
})
export class ListingPage {
  private readonly api = inject(SalesApi);
  private readonly messages = inject(Messages);

  readonly id = input.required<string>();

  protected readonly describeError = describeError;
  protected readonly money = formatMoney;
  protected readonly inBoth = inBoth;
  protected readonly statuses = LISTING_STATUSES;
  protected readonly conditions = options(SALE_CONDITIONS);
  protected readonly conditionNames = SALE_CONDITIONS;
  protected readonly defects = DEFECTS;
  protected readonly longestTitle = LONGEST_TITLE;
  protected readonly mostPhotos = MOST_PHOTOS;

  protected readonly detail = httpResource<ListingDetail>(() => `/api/listings/${this.id()}`);
  protected readonly currencies = httpResource<{ reporting: string | null; known: string[] }>(
    () => '/api/currencies',
  );
  private readonly media = httpResource<MediaItem[]>(() => {
    const cymbal = this.detail.value()?.listing.cymbal.id;
    return cymbal && `/api/cymbals/${cymbal}/media`;
  });

  private readonly suggestions = httpResource<MarketSuggestions[]>(() => {
    const cymbal = this.detail.value()?.listing.cymbal.id;
    return cymbal && `/api/cymbals/${cymbal}/price-suggestions`;
  });
  /** What the owner approved, or the suggestion that is still to be decided, for each market. */
  protected readonly advised = computed<Money[]>(() =>
    this.suggestions.hasValue()
      ? this.suggestions
          .value()
          .map(advisedPrice)
          .filter((price) => price !== null)
      : [],
  );

  private readonly saved = computed<Draft | null>(() => {
    const detail = this.detail.value();
    if (!detail) {
      return null;
    }
    const { price, ...rest } = detail.listing.content;
    return {
      ...rest,
      amount: price ? String(price.amount) : '',
      currency:
        price?.currency ??
        detail.estimate?.amount.currency ??
        detail.cost?.currency ??
        this.currencies.value()?.reporting ??
        'MXN',
    };
  });
  /** An empty price is filled in. It counts as a change, so nothing is saved without the owner. */
  protected readonly draft = linkedSignal<{ saved: Draft | null; advised: Money[] }, Draft | null>({
    source: () => ({ saved: this.saved(), advised: this.advised() }),
    computation: ({ saved, advised }, previous) => {
      const draft = previous && previous.source.saved === saved ? previous.value : saved;
      const price = advised.find((each) => each.currency === draft?.currency) ?? advised[0];
      return draft && !saved?.amount && !draft.amount && price
        ? { ...draft, amount: String(price.amount), currency: price.currency }
        : draft;
    },
  });
  protected readonly changed = computed(
    () => JSON.stringify(this.draft()) !== JSON.stringify(this.saved()),
  );
  /** A price that was only filled in is no reason to hold anybody back. */
  private readonly written = linkedSignal({ source: this.saved, computation: () => false });
  protected readonly margin = signal(10);
  protected readonly suggested = computed(() => {
    const estimate = this.detail.value()?.estimate?.amount;
    return estimate ? { ...estimate, amount: askingPrice(estimate.amount, this.margin()) } : null;
  });
  /** What the owner adds to the purchase cost. Null until there is a usual one or it is typed. */
  protected readonly costMargin = linkedSignal(() => this.detail.value()?.marginPercent ?? null);
  protected readonly fromCost = computed(() => {
    const cost = this.detail.value()?.cost;
    const margin = this.costMargin();
    return cost && margin !== null ? { ...cost, amount: askingPrice(cost.amount, margin) } : null;
  });
  protected readonly otherPhotos = computed(() =>
    (this.detail.value()?.usablePhotos ?? []).filter((id) => !this.draft()?.photos.includes(id)),
  );
  protected readonly reports = computed(() => {
    const next = this.detail.value()?.listing.next ?? [];
    return REPORTS.filter((each) => next.includes(each.status));
  });

  /** Published prices are changed on the marketplace first, and then here. */
  protected readonly repricing = signal(false);
  protected readonly live = computed(() => {
    const listing = this.detail.value()?.listing;
    return Boolean(listing && !listing.editable && listing.next.length);
  });

  /** The report being written, if any. */
  protected readonly reporting = signal<ListingStatus | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  constructor() {
    protectUnsaved(() => this.written() && this.changed());
    reloadWithCurrency(() => {
      // Loading it again would throw away what is being written.
      if (!this.changed()) {
        this.detail.reload();
      }
    });
  }

  protected photo(id: string): MediaItem | undefined {
    return this.media.hasValue() ? this.media.value().find((each) => each.id === id) : undefined;
  }

  protected wait({ arrival }: Listing): string {
    return describeWait({ status: 'ORDERED', ...arrival });
  }

  protected write(change: Partial<Draft>): void {
    this.draft.update((draft) => draft && { ...draft, ...change });
    this.written.set(true);
  }

  protected chooseCondition(value: string): void {
    this.write({ condition: (value || null) as SaleCondition | null });
  }

  protected usePrice(price: Money): void {
    this.write({ amount: String(price.amount), currency: price.currency });
  }

  protected addPhoto(id: string): void {
    this.write({ photos: [...this.draft()!.photos, id] });
  }

  protected removePhoto(id: string): void {
    this.write({ photos: this.draft()!.photos.filter((each) => each !== id) });
  }

  protected moveEarlier(index: number): void {
    const photos = [...this.draft()!.photos];
    [photos[index - 1], photos[index]] = [photos[index], photos[index - 1]];
    this.write({ photos });
  }

  protected save(listing: Listing): Promise<void> {
    return this.run(async () => {
      await this.send(listing);
      this.messages.say(t('Saved.'));
    });
  }

  protected approve(listing: Listing): Promise<void> {
    return this.run(async () => {
      let version = listing.version;
      if (this.changed()) {
        await this.send(listing);
        version++;
      }
      await this.api.approve(listing.id, version);
    });
  }

  protected renewNote(listing: Listing): Promise<void> {
    return this.run(async () => {
      let version = listing.version;
      if (listing.editable && this.changed()) {
        await this.send(listing);
        version++;
      }
      await this.api.renewDeliveryNote(listing.id, version);
    });
  }

  protected report(listing: Listing, url: string, note: string): Promise<void> {
    return this.run(async () => {
      await this.api.report(listing, this.reporting()!, url.trim() || null, note.trim() || null);
      this.reporting.set(null);
    });
  }

  protected sell(listing: Listing, sale: SaleInput): Promise<void> {
    return this.run(async () => {
      await this.api.recordSale(listing.cymbal.id, sale);
      this.reporting.set(null);
    });
  }

  protected reprice(listing: Listing, amount: string): Promise<void> {
    const currency = listing.content.price!.currency;
    return this.run(async () => {
      await this.api.reprice(listing, { amount: Number(amount), currency });
      this.repricing.set(false);
    });
  }

  private send(listing: Listing): Promise<unknown> {
    const { amount, currency, ...rest } = this.draft()!;
    return this.api.edit(listing.id, listing.version, {
      ...rest,
      price: amount ? { amount: Number(amount), currency } : null,
    });
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    const typed = this.draft();
    try {
      await action();
      this.detail.reload();
    } catch (error) {
      this.error.set(describeError(error));
      // Saving may have worked and only the approval failed. What was typed stays either way.
      const now = await this.api.load(this.id()).catch(() => null);
      if (now) {
        this.detail.set(now);
        this.draft.set(typed);
        this.written.set(true);
      }
    }
    this.busy.set(false);
  }
}
