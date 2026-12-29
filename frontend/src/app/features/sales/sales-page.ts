import { httpResource } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { LocalDatePipe, TranslatePipe, t } from '../../shared/i18n/i18n';
import { formatMoney, inBoth } from '../../shared/money';
import { reloadWithCurrency } from '../../shared/reporting-currency';
import { Cover } from '../media/media.api';
import { describeWait } from '../deliveries/deliveries.api';
import { WaitingPrices } from '../pricing/waiting-prices';
import {
  LISTING_STATUSES,
  Listing,
  MOST_EXPORTED,
  SalesApi,
  SellingSetup,
  isComplete,
  isExportable,
} from './sales.api';

/** Every listing, and the way of the approved ones to ZapLister. */
@Component({
  selector: 'cv-sales-page',
  imports: [LocalDatePipe, RouterLink, TranslatePipe, WaitingPrices],
  templateUrl: './sales-page.html',
  styleUrl: './sales-page.scss',
})
export class SalesPage {
  private readonly api = inject(SalesApi);

  protected readonly statuses = LISTING_STATUSES;
  protected readonly describeError = describeError;
  protected readonly money = formatMoney;
  protected readonly inBoth = inBoth;
  protected readonly exportable = isExportable;
  protected readonly listings = httpResource<Listing[]>(() => '/api/listings');
  protected readonly setup = httpResource<SellingSetup>(() => '/api/sales/setup');
  protected readonly ready = computed(() => {
    const setup = this.setup.value();
    return Boolean(setup && isComplete(setup));
  });

  private readonly all = computed(() => this.listings.value() ?? []);
  /** Text, so that the same cymbals are not asked for again when a listing changes. */
  private readonly cymbals = computed(() =>
    [...new Set(this.all().map((each) => each.cymbal.id))].sort().slice(0, 100).join(','),
  );
  private readonly covers = httpResource<Cover[]>(() =>
    this.cymbals() ? `/api/media/covers?cymbalIds=${this.cymbals()}` : undefined,
  );
  protected readonly groups = computed(() => {
    const having = (...statuses: Listing['status'][]) =>
      this.all().filter((each) => statuses.includes(each.status));
    return [
      { title: t('To finish'), listings: having('DRAFT') },
      { title: t('For ZapLister'), listings: having('READY', 'EXPORTED', 'FAILED') },
      { title: t('On the marketplace'), listings: having('PUBLISHED', 'PAUSED', 'RESERVED') },
      { title: t('Finished'), listings: having('SOLD', 'REMOVED') },
    ].filter((group) => group.listings.length);
  });

  /** Until the owner changes something, everything approved and not exported yet. */
  private readonly picked = signal<ReadonlySet<string> | null>(null);
  protected readonly chosen = computed(() => {
    const picked = this.picked();
    return this.all()
      .filter(isExportable)
      .filter((each) => (picked ? picked.has(each.id) : each.status === 'READY'))
      .map((each) => each.id);
  });
  protected readonly tooMany = computed(() => this.chosen().length > MOST_EXPORTED);
  protected readonly most = MOST_EXPORTED;
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly exported = signal<string | null>(null);

  constructor() {
    reloadWithCurrency(() => this.listings.reload());
  }

  protected cover(listing: Listing): string | null {
    const covers = this.covers.hasValue() ? this.covers.value() : [];
    return covers.find((each) => each.cymbalId === listing.cymbal.id)?.thumbnail ?? null;
  }

  protected wait({ arrival }: Listing): string {
    return describeWait({ status: 'ORDERED', ...arrival });
  }

  protected toggle(id: string): void {
    const next = new Set(this.chosen());
    if (!next.delete(id)) {
      next.add(id);
    }
    this.picked.set(next);
  }

  protected async export(): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    this.exported.set(null);
    try {
      const { name, file } = await this.api.export(this.chosen());
      const link = document.createElement('a');
      link.href = URL.createObjectURL(file);
      link.download = name;
      link.click();
      // The browser needs the address a moment longer than the click takes.
      setTimeout(() => URL.revokeObjectURL(link.href), 60_000);
      this.exported.set(name);
      this.picked.set(null);
    } catch (error) {
      this.error.set(describeError(error));
    }
    this.listings.reload();
    this.busy.set(false);
  }
}
