import { httpResource } from '@angular/common/http';
import { Component, computed, inject, input } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { LocalDatePipe, Phrase, TranslatePipe, t, text } from '../../shared/i18n/i18n';
import { formatMoney } from '../../shared/money';
import { Cover } from '../media/media.api';
import { AdminOrder, AdminOrders, PAYMENTS, turnsOf } from './orders.api';

const TABS = {
  ship: text('To ship'),
  look: text('Needs a look'),
  shipped: text('Shipped'),
  all: text('All orders'),
} satisfies Record<string, Phrase>;
type Tab = keyof typeof TABS;

/** The server gives pictures for at most as many cymbals at once. */
const MOST_COVERS = 100;

const plain = (written: string) =>
  written
    .normalize('NFD')
    .replace(/\p{Diacritic}/gu, '')
    .toLowerCase();

/** Every purchase in the shop, and whether customers can pay at all. */
@Component({
  selector: 'cv-orders-page',
  imports: [LocalDatePipe, RouterLink, TranslatePipe],
  template: `
    <div class="page-head">
      <h1>{{ 'Orders' | t }}</h1>
    </div>
    @if (found.error(); as problem) {
      <p class="notice error" role="alert">
        {{ describeError(problem) }}
        <button type="button" class="text-button" (click)="found.reload()">
          {{ 'Try again' | t }}
        </button>
      </p>
    } @else if (!found.hasValue()) {
      <p class="muted" role="status">{{ 'Loading…' | t }}</p>
    } @else {
      @let all = found.value();
      @switch (all.mode) {
        @case ('OFF') {
          <p class="notice">
            {{ 'Paying online is off. The guide for the host says how to set up Stripe.' | t }}
          </p>
        }
        @case ('TEST') {
          <p class="notice">
            {{
              'Stripe is in test mode. Only admins can check out, and no money moves. The cymbals of a test order are still marked as sold.'
                | t
            }}
          </p>
        }
        @case ('LIVE_NOT_APPROVED') {
          <p class="notice">
            {{
              'There are live keys of Stripe, but selling is not approved in the settings yet, so nobody can pay.'
                | t
            }}
          </p>
        }
      }
      @if (all.mode !== 'OFF' && !all.emails) {
        <p class="notice">
          {{ 'Emails about orders don’t go out yet, so look here for new orders.' | t }}
        </p>
      }
      @if (all.orders.length) {
        <div class="tools">
          <div class="tabs" role="group" [attr.aria-label]="'Show' | t">
            @for (each of tabs; track each.key) {
              <button
                type="button"
                class="button"
                [attr.aria-pressed]="tab() === each.key"
                (click)="go(each.key, q() ?? '')"
              >
                {{ each.label | t }} ({{ groups()[each.key].length }})
              </button>
            }
          </div>
          <div class="field">
            <label for="order-search">{{ 'Search' | t }}</label>
            <input
              #search
              id="order-search"
              type="search"
              autocomplete="off"
              [placeholder]="'Number, customer or cymbal' | t"
              [value]="q() ?? ''"
              (input)="go(tab(), search.value)"
            />
          </div>
        </div>
      }
      <ul>
        @for (each of shown(); track each.order.id) {
          @let one = each.order;
          <li>
            <a class="panel" [routerLink]="['/orders', one.id]">
              <span class="pictures">
                @for (line of one.lines.slice(0, 3); track line.cymbalId) {
                  <img
                    [src]="pictures().get(line.cymbalId) ?? '/case/cymbal-face.webp'"
                    alt=""
                    loading="lazy"
                  />
                }
              </span>
              <span class="about">
                <strong>
                  {{ one.number }}
                  @if (one.test) {
                    <span class="muted">· {{ 'Test' | t }}</span>
                  }
                </strong>
                <span>{{ namesOf(each) }}</span>
                <span class="muted">
                  {{ one.createdAt | date: 'medium' }}
                  @if (each.contact.name ?? each.contact.email; as who) {
                    · {{ who }}
                  }
                </span>
              </span>
              <span class="side">
                <span>{{ formatMoney(one.total) }}</span>
                <strong [class.problem]="isIn('look', each)" [class.ship]="isIn('ship', each)">{{
                  stateOf(each)
                }}</strong>
              </span>
            </a>
          </li>
        } @empty {
          <li class="muted" role="status">{{ nothing() }}</li>
        }
      </ul>
    }
  `,
  styles: `
    .tools {
      display: flex;
      flex-wrap: wrap;
      align-items: end;
      justify-content: space-between;
      gap: 1rem;
    }
    .tools .field {
      flex: 1 1 16rem;
      max-width: 26rem;
    }
    .tabs {
      display: flex;
      flex-wrap: wrap;
      gap: 0.5rem;
    }
    .tabs [aria-pressed='true'] {
      border-color: var(--bronze);
      background: var(--bronze-wash);
    }
    ul {
      display: grid;
      gap: 0.75rem;
      margin: 1rem 0 0;
      padding: 0;
      list-style: none;
    }
    a.panel {
      display: grid;
      grid-template-columns: auto 1fr auto;
      align-items: center;
      gap: 0.5rem 1rem;
      color: inherit;
      text-decoration: none;
      overflow-wrap: anywhere;
    }
    .pictures {
      display: flex;
    }
    .pictures img {
      width: 3.5rem;
      aspect-ratio: 1;
      border-radius: var(--radius);
      background: var(--ground);
      object-fit: cover;
    }
    .pictures img + img {
      margin-left: -1.75rem;
      box-shadow: -3px 0 6px rgb(0 0 0 / 0.5);
    }
    .about {
      display: grid;
      min-width: 0;
    }
    .side {
      display: grid;
      justify-items: end;
      text-align: end;
    }
    .side strong {
      font-weight: 600;
    }
    .problem {
      color: var(--danger);
    }
    .ship {
      color: var(--bronze);
    }
    @media (max-width: 40rem) {
      a.panel {
        grid-template-columns: auto 1fr;
      }
      .side {
        grid-column: 1 / -1;
        display: flex;
        justify-content: space-between;
      }
    }
  `,
})
export class OrdersPage {
  private readonly router = inject(Router);

  /** Query parameters, so that the back button and links bring the same orders. */
  readonly show = input<string>();
  readonly q = input<string>();

  protected readonly found = httpResource<AdminOrders>(() => '/api/orders');
  protected readonly formatMoney = formatMoney;
  protected readonly describeError = describeError;
  protected readonly tabs = (Object.keys(TABS) as Tab[]).map((key) => ({ key, label: TABS[key] }));

  protected readonly groups = computed<Record<Tab, AdminOrder[]>>(() => {
    const answer = this.found.hasValue() ? this.found.value() : null;
    const turns = answer && turnsOf(answer);
    return {
      ship: turns?.toShip ?? [],
      look: turns?.toLookAt ?? [],
      shipped: (answer?.orders ?? []).filter((each) => each.order.shipment),
      all: answer?.orders ?? [],
    };
  });
  /** Without a choice, what has to be sent comes first. */
  protected readonly tab = computed<Tab>(() => {
    const wanted = this.show();
    if (wanted && Object.hasOwn(TABS, wanted)) {
      return wanted as Tab;
    }
    return this.groups().ship.length ? 'ship' : 'all';
  });
  protected readonly shown = computed(() => {
    const words = plain(this.q() ?? '')
      .split(/\s+/)
      .filter(Boolean);
    return this.groups()[this.tab()].filter(({ order, contact, delivery }) => {
      const about = plain(
        [
          order.number,
          contact.name,
          contact.email,
          delivery.name,
          ...order.lines.map((line) => line.name),
        ].join(' '),
      );
      return words.every((word) => about.includes(word));
    });
  });
  protected readonly nothing = computed(() => {
    if (!this.groups().all.length) {
      return t('No orders yet.');
    }
    if (this.q()?.trim()) {
      return t('No order fits this search.');
    }
    return this.tab() === 'ship' ? t('Nothing to ship right now.') : t('No orders here.');
  });

  private readonly covers = httpResource<Cover[]>(() => {
    const ids = new Set(
      this.groups().all.flatMap((each) => each.order.lines.map((line) => line.cymbalId)),
    );
    return ids.size
      ? `/api/media/covers?cymbalIds=${[...ids].slice(0, MOST_COVERS).join(',')}`
      : undefined;
  });
  /** While they load, or without one, a cymbal is drawn. */
  protected readonly pictures = computed(
    () =>
      new Map(
        this.covers.hasValue()
          ? this.covers.value().map((each) => [each.cymbalId, each.thumbnail])
          : [],
      ),
  );

  protected isIn(tab: Tab, order: AdminOrder): boolean {
    return this.groups()[tab].includes(order);
  }

  protected namesOf({ order }: AdminOrder): string {
    return order.lines.map((line) => line.name).join(', ');
  }

  protected stateOf(each: AdminOrder): string {
    if (this.isIn('look', each)) {
      return t('Needs a look');
    }
    if (each.order.status === 'REFUNDED') {
      return t('Refunded');
    }
    if (each.order.shipment) {
      return t('Shipped');
    }
    return this.isIn('ship', each) ? t('To ship') : PAYMENTS[each.order.payment];
  }

  protected go(show: Tab, q: string): void {
    void this.router.navigate([], {
      queryParams: { show, q: q || null },
      replaceUrl: true,
      scroll: 'manual',
    });
  }
}
