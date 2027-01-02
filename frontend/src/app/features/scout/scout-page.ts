import { httpResource } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { FromServerPipe, LocalDatePipe, TranslatePipe, t } from '../../shared/i18n/i18n';
import { formatMoney } from '../../shared/money';
import {
  AVAILABILITY,
  CATEGORIES,
  CONDITIONS,
  CRITERIA,
  CorrectionInput,
  DECISIONS,
  DecisionAction,
  Execution,
  FORMATS,
  Offer,
  OfferDetail,
  Overview,
  PRIORITIES,
  PROPOSALS,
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
  VerdictInput,
  Verdicts,
  safeLink,
} from './scout.api';
import { SearchForm } from './search-form';
import { MakeOffer } from './make-offer';
import { QuoteCard } from './quote-card';
import { VerdictForm } from './verdict-form';

type Tab = 'overview' | 'finds' | 'searches' | 'sources' | 'activity';
const TABS: Tab[] = ['overview', 'finds', 'searches', 'sources', 'activity'];

const ONLY_CYMBALS = 'scout.only-cymbals';

function rememberedOnlyCymbals(): boolean {
  try {
    return localStorage.getItem(ONLY_CYMBALS) === 'true';
  } catch {
    return false;
  }
}

/**
 * Gear Scout: saved searches on outside marketplaces, and what they found. Every find stays the
 * provider's: it is credited, linked to its page and never shown as a cymbal of the vault.
 */
@Component({
  selector: 'cv-scout-page',
  imports: [
    FromServerPipe,
    LocalDatePipe,
    MakeOffer,
    QuoteCard,
    RouterLink,
    SearchForm,
    TranslatePipe,
    VerdictForm,
  ],
  templateUrl: './scout-page.html',
  styleUrls: ['./scout-page.scss', './scout-finds.scss'],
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
  protected readonly proposals = PROPOSALS;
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
  /** Leaves out what is no cymbal or in doubt, on every shelf, until it is switched off. */
  protected readonly onlyCymbals = signal(rememberedOnlyCymbals());
  protected readonly page = signal(0);
  protected readonly withArchived = signal(false);
  /** The id of the search being changed, "new", or null. */
  protected readonly editing = signal<string | null>(null);
  protected readonly opened = signal<string | null>(null);
  /** The find judged last, whose reasons are asked for. */
  protected readonly judged = signal<string | null>(null);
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
          params: {
            shelf: this.shelf(),
            // What is set aside is there because it seems to be none.
            cymbals: this.onlyCymbals() && this.shelf() !== 'SET_ASIDE',
            text: this.text(),
            page: this.page(),
            size: 24,
          },
        }
      : undefined,
  );
  protected readonly verdicts = httpResource<Verdicts>(() =>
    this.tab() === 'finds' ? '/api/marketwatch/verdicts' : undefined,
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

  /**
   * Finds that were decided on this page and no longer belong on the shelf. They stay in sight until
   * the owner goes on, so nothing moves while judging.
   */
  protected readonly decided = computed(() => {
    const shelf = this.shelf();
    const items = this.offers.hasValue() ? this.offers.value().items : [];
    return items.filter((offer) => {
      if (shelf === 'OFFERED') {
        return !offer.proposal;
      }
      if (shelf === 'SET_ASIDE') {
        return !offer.setAside;
      }
      if (shelf === 'GOOD_DEALS' || shelf === 'NOT_DEALS') {
        return offer.verdict?.good !== (shelf === 'GOOD_DEALS');
      }
      return shelf in REVIEW_STATES && offer.state !== shelf;
    }).length;
  });

  protected show(tab: Tab): void {
    this.tab.set(tab);
    this.page.set(0);
    this.editing.set(null);
    this.opened.set(null);
    this.judged.set(null);
    this.message.set(null);
    void this.router.navigate([], { queryParams: { tab }, replaceUrl: true });
  }

  protected chooseShelf(shelf: Shelf): void {
    this.shelf.set(shelf);
    this.page.set(0);
    this.opened.set(null);
    this.judged.set(null);
  }

  protected toggleCymbals(): void {
    const on = !this.onlyCymbals();
    this.onlyCymbals.set(on);
    this.chooseShelf(this.shelf());
    try {
      localStorage.setItem(ONLY_CYMBALS, String(on));
    } catch {
      // Then it is only kept until the page is left.
    }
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
    if (c.leftOut.length) {
      parts.push(t('without {0}', c.leftOut.join(', ')));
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

  /** The owner's own diameter, weight, box or country of manufacture, and the total follows. */
  protected async correct(offer: Offer, correction: CorrectionInput): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    this.message.set(null);
    try {
      const corrected = await this.api.correct(offer, correction);
      this.replace(corrected);
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
    }
  }

  /** The rules were wrong: the find goes back to the new ones, and the rules leave it alone. */
  protected async confirmCymbal(offer: Offer): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    this.message.set(null);
    try {
      this.replace(await this.api.confirmCymbal(offer));
      this.message.set(t('It is among the new finds again.'));
    } catch (error) {
      this.error.set(describeError(error));
    }
    this.busy.set(false);
  }

  /** An offer that was sent or answered. The find stays in sight, whatever the shelf. */
  protected proposed(offer: Offer): void {
    this.replace(offer);
    this.detail.reload();
  }

  private replace(changed: Offer): void {
    this.offers.update(
      (page) =>
        page && {
          ...page,
          items: page.items.map((each) => (each.id === changed.id ? changed : each)),
        },
    );
  }

  /** Keeps the verdict and changes only this find on the page. */
  protected async judge(offer: Offer, verdict: VerdictInput): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    this.message.set(null);
    try {
      const judged = await this.api.judge(offer, verdict);
      this.replace(judged);
      this.judged.set(judged.id);
      this.verdicts.reload();
      this.detail.reload();
    } catch (error) {
      this.error.set(describeError(error));
      this.reload();
    }
    this.busy.set(false);
  }

  protected judgeAs(offer: Offer, good: boolean): Promise<void> {
    const kept = offer.verdict;
    return this.judge(offer, {
      good,
      reasons: kept?.good === good ? kept.reasons : [],
      item: kept?.item ?? null,
      most: kept?.most?.amount ?? null,
      currency: kept?.most?.currency ?? null,
    });
  }

  /** Decided finds leave the shelf, so what comes next moves up into their place. */
  protected next(): void {
    this.judged.set(null);
    this.opened.set(null);
    if (!this.decided()) {
      this.page.set(this.page() + 1);
      return;
    }
    const { total, size } = this.offers.value()!;
    const last = Math.max(0, Math.ceil((total - this.decided()) / size) - 1);
    if (this.page() > last) {
      this.page.set(last);
    } else {
      this.offers.reload();
    }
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
    this.verdicts.reload();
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
