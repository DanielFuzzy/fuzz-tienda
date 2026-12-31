import { httpResource } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { FromServerPipe, LocalDatePipe, TranslatePipe, t } from '../../shared/i18n/i18n';
import { formatMoney } from '../../shared/money';
import {
  AVAILABILITY,
  CATEGORIES,
  CONDITIONS,
  CRITERIA,
  DECISIONS,
  DecisionAction,
  Execution,
  FORMATS,
  Offer,
  OfferDetail,
  Overview,
  PRIORITIES,
  Page,
  Provider,
  REVIEW_STATES,
  RUN_STATUSES,
  SHELVES,
  SUBSCRIPTION_STATES,
  SUPPORT,
  ScoutApi,
  SearchDefinition,
  Shelf,
  Subscription,
  TRIGGERS,
  safeLink,
} from './scout.api';
import { SearchForm } from './search-form';

type Tab = 'overview' | 'finds' | 'searches' | 'sources' | 'activity';
const TABS: Tab[] = ['overview', 'finds', 'searches', 'sources', 'activity'];

/**
 * Gear Scout: saved searches on outside marketplaces, and what they found. Every find stays the
 * provider's: it is credited, linked to its page and never shown as a cymbal of the vault.
 */
@Component({
  selector: 'cv-scout-page',
  imports: [FromServerPipe, LocalDatePipe, SearchForm, TranslatePipe],
  templateUrl: './scout-page.html',
  styleUrl: './scout-page.scss',
})
export class ScoutPage {
  private readonly api = inject(ScoutApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);

  protected readonly tabs = TABS;
  protected readonly tabNames: Record<Tab, string> = {
    get overview() {
      return t('Overview');
    },
    get finds() {
      return t('Finds');
    },
    get searches() {
      return t('Searches');
    },
    get sources() {
      return t('Sources');
    },
    get activity() {
      return t('Activity');
    },
  };
  protected readonly categories = CATEGORIES;
  protected readonly conditions = CONDITIONS;
  protected readonly formats = FORMATS;
  protected readonly priorities = PRIORITIES;
  protected readonly shelves = SHELVES;
  protected readonly shelfKeys = Object.keys(SHELVES) as Shelf[];
  protected readonly reviewStates = REVIEW_STATES;
  protected readonly decisions = DECISIONS;
  protected readonly runStatuses = RUN_STATUSES;
  protected readonly triggers = TRIGGERS;
  protected readonly subscriptionStates = SUBSCRIPTION_STATES;
  protected readonly criteria = CRITERIA;
  protected readonly support = SUPPORT;
  protected readonly availability = AVAILABILITY;
  protected readonly formatMoney = formatMoney;
  protected readonly safeLink = safeLink;
  protected readonly describeError = describeError;

  protected readonly tab = signal<Tab>(this.chosenTab());
  protected readonly shelf = signal<Shelf>('NEW');
  protected readonly text = signal('');
  protected readonly page = signal(0);
  protected readonly withArchived = signal(false);
  /** The id of the search being changed, "new", or null. */
  protected readonly editing = signal<string | null>(null);
  protected readonly opened = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly message = signal<string | null>(null);
  protected readonly tests = signal<Record<string, { ok: boolean; message: string }>>({});

  protected readonly overview = httpResource<Overview>(() =>
    this.tab() === 'overview' ? '/api/marketwatch/overview' : undefined,
  );
  protected readonly offers = httpResource<Page<Offer>>(() =>
    this.tab() === 'finds'
      ? {
          url: '/api/marketwatch/opportunities',
          params: { shelf: this.shelf(), text: this.text(), page: this.page(), size: 24 },
        }
      : undefined,
  );
  protected readonly detail = httpResource<OfferDetail>(() => {
    const id = this.opened();
    return id ? `/api/marketwatch/opportunities/${id}` : undefined;
  });
  protected readonly searches = httpResource<SearchDefinition[]>(() =>
    this.tab() === 'searches' || this.tab() === 'overview'
      ? { url: '/api/marketwatch/search-definitions', params: { archived: this.withArchived() } }
      : undefined,
  );
  protected readonly providers = httpResource<Provider[]>(() =>
    this.tab() === 'sources' || this.tab() === 'searches'
      ? '/api/marketwatch/providers'
      : undefined,
  );
  protected readonly runs = httpResource<Page<Execution>>(() =>
    this.tab() === 'activity'
      ? { url: '/api/marketwatch/executions', params: { page: this.page(), size: 30 } }
      : undefined,
  );

  protected readonly pages = computed(() => {
    const found = this.offers.hasValue() ? this.offers.value() : null;
    return found ? Math.max(1, Math.ceil(found.total / found.size)) : 1;
  });

  protected show(tab: Tab): void {
    this.tab.set(tab);
    this.page.set(0);
    this.editing.set(null);
    this.opened.set(null);
    this.message.set(null);
    void this.router.navigate([], { queryParams: { tab }, replaceUrl: true });
  }

  protected chooseShelf(shelf: Shelf): void {
    this.shelf.set(shelf);
    this.page.set(0);
    this.opened.set(null);
  }

  protected price(offer: Offer): string | null {
    return offer.price ? formatMoney(offer.price) : null;
  }

  protected shipping(offer: Offer): string | null {
    if (!offer.shipping) {
      return null;
    }
    return offer.shipping.amount === 0
      ? t('Free shipping')
      : t('{0} shipping', formatMoney(offer.shipping));
  }

  protected words(search: SearchDefinition): string {
    const c = search.criteria;
    return [c.brand, c.model, c.size, c.keywords].filter((part) => !!part).join(' ');
  }

  protected limits(search: SearchDefinition): string[] {
    const c = search.criteria;
    const parts: string[] = [];
    if (c.minCondition) {
      parts.push(t('{0} or better', CONDITIONS[c.minCondition]));
    }
    if (c.minPrice !== null || c.maxPrice !== null) {
      const from =
        c.minPrice !== null ? formatMoney({ amount: c.minPrice, currency: c.currency! }, true) : '';
      const to =
        c.maxPrice !== null ? formatMoney({ amount: c.maxPrice, currency: c.currency! }, true) : '';
      parts.push(from && to ? `${from} – ${to}` : to ? t('up to {0}', to) : t('from {0}', from));
    }
    if (c.itemCountry) {
      parts.push(t('in {0}', c.itemCountry));
    }
    if (c.shipsToCountry) {
      parts.push(t('ships to {0}', c.shipsToCountry));
    }
    return parts;
  }

  protected schedule(subscription: Subscription): string {
    const s = subscription.schedule;
    if (s.kind === 'DAILY') {
      return t('Daily at {0} ({1})', s.at?.slice(0, 5) ?? '', s.zone);
    }
    return s.hours === 1 ? t('Every hour') : t('Every {0} hours', s.hours ?? '');
  }

  protected notSupported(subscription: Subscription) {
    return subscription.support.filter((one) => one.support !== 'SUPPORTED');
  }

  protected saved(): void {
    this.editing.set(null);
    this.searches.reload();
  }

  protected async run(subscription: Subscription): Promise<void> {
    await this.act(async () => {
      await this.api.run(subscription);
      this.message.set(t('The search started. Its finds appear under Finds.'));
    });
  }

  protected step(subscription: Subscription, step: 'pause' | 'resume' | 'archive'): Promise<void> {
    return this.act(() => this.api.step(subscription, step));
  }

  protected copy(search: SearchDefinition): Promise<void> {
    return this.act(async () => {
      const { id } = await this.api.copy(search.id);
      this.editing.set(id);
    });
  }

  protected archive(search: SearchDefinition, step: 'archive' | 'restore'): Promise<void> {
    return this.act(() => this.api.archive(search, step));
  }

  protected decide(
    offer: Offer,
    action: DecisionAction,
    reason: string | null = null,
  ): Promise<void> {
    return this.act(() => this.api.decide(offer, action, reason?.trim() || null));
  }

  protected note(offer: Offer, note: string): Promise<void> {
    return this.act(async () => {
      await this.api.note(offer, note.trim() || null);
      this.message.set(t('The note is saved.'));
    });
  }

  protected refresh(offer: Offer): Promise<void> {
    return this.act(() => this.api.refresh(offer));
  }

  protected async test(provider: Provider): Promise<void> {
    await this.act(async () => {
      const result = await this.api.test(provider.key);
      this.tests.update((before) => ({ ...before, [provider.key]: result }));
    });
  }

  protected marketplaceIds(provider: Provider): string {
    return provider.marketplaces.map((market) => market.id).join(', ');
  }

  private async act(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    this.message.set(null);
    try {
      await action();
    } catch (error) {
      this.error.set(describeError(error));
    }
    this.reload();
    this.busy.set(false);
  }

  private reload(): void {
    this.overview.reload();
    this.offers.reload();
    this.detail.reload();
    this.searches.reload();
    this.providers.reload();
    this.runs.reload();
  }

  private chosenTab(): Tab {
    const asked = this.route.snapshot.queryParamMap.get('tab') as Tab | null;
    return asked && TABS.includes(asked) ? asked : 'overview';
  }
}
