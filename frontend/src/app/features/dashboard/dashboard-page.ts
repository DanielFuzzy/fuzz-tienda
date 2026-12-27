import { httpResource } from '@angular/common/http';
import { Component, computed, effect } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { CYMBAL_TYPES, CollectionSummary, CymbalSummary, Page } from '../collection/collection.api';
import { approximately, formatMoney, inBoth } from '../../shared/money';
import { reloadWithCurrency } from '../../shared/reporting-currency';
import { Acquisition, AcquisitionSummary, sourceLabel } from '../acquisitions/acquisitions.api';
import { OpenDelivery, describeWait } from '../deliveries/deliveries.api';
import { ScanButton } from '../ingestion/scan-button';
import { StorageSummary } from '../storage/storage.api';
import { ValuationSummary } from '../valuation/valuation.api';
import { CymbalList } from '../collection/cymbal-list';
import { Distribution } from './distribution';
import { FromServerPipe, LocalDatePipe, TranslatePipe, t } from '../../shared/i18n/i18n';

const POLL_MILLISECONDS = 2500;

@Component({
  selector: 'cv-dashboard-page',
  imports: [
    TranslatePipe,
    FromServerPipe,
    CymbalList,
    LocalDatePipe,
    Distribution,
    RouterLink,
    ScanButton,
  ],
  template: `
    <div class="page-head">
      <h1>{{ 'Dashboard' | t }}</h1>
      <cv-scan-button />
    </div>
    @if (summary.error(); as error) {
      <p class="notice error" role="alert">
        {{ describeError(error) }}
        <button type="button" class="text-button" (click)="summary.reload()">
          {{ 'Try again' | t }}
        </button>
      </p>
    } @else if (summary.hasValue()) {
      @let figures = summary.value();
      @if (figures.cymbals === 0) {
        <section class="panel">
          <h2>{{ 'The vault is empty' | t }}</h2>
          <p>
            {{
              'Scan your first cymbals from photos. Each gets its own record, with specifications and history.'
                | t
            }}
          </p>
        </section>
      } @else {
        <dl>
          <div>
            <dt>{{ figures.cymbals === 1 ? ('Cymbal' | t) : ('Cymbals' | t) }}</dt>
            <dd>{{ figures.cymbals }}</dd>
          </div>
          <div>
            <dt>
              {{ figures.manufacturers === 1 ? ('Manufacturer' | t) : ('Manufacturers' | t) }}
            </dt>
            <dd>{{ figures.manufacturers }}</dd>
          </div>
          <div>
            <dt>{{ 'Condition not assessed' | t }}</dt>
            <dd>{{ figures.withoutAssessment }}</dd>
          </div>
          @if (storage.hasValue()) {
            <div>
              <dt>{{ 'Not stored' | t }}</dt>
              <dd>{{ storage.value().notStored.length }}</dd>
            </div>
            <div>
              <dt>{{ 'count|Stored' | t }}</dt>
              <dd>{{ storage.value().stored }}</dd>
            </div>
          }
        </dl>
        <dl>
          @if (cost(); as paid) {
            <div>
              <dt>{{ 'Paid for {0} of {1} cymbals' | t: paid.known : paid.cymbals }}</dt>
              <dd>{{ paid.amount }}</dd>
            </div>
          }
          @if (value(); as worth) {
            <div>
              <dt>
                {{ 'Estimated value of {0} of {1} cymbals' | t: worth.known : worth.cymbals }}
              </dt>
              <dd>{{ worth.amount }}</dd>
            </div>
          }
        </dl>
        @if (deliveries.hasValue() && deliveries.value().length) {
          <section class="panel way" aria-labelledby="way-heading">
            <div class="section-head">
              <h2 id="way-heading">{{ 'On their way' | t }}</h2>
              <a routerLink="/deliveries">{{ 'See all deliveries' | t }}</a>
            </div>
            <ul>
              @for (item of deliveries.value().slice(0, 4); track item.acquisitionId) {
                <li>
                  <a [routerLink]="['/cymbals', item.cymbal.id]">{{ item.cymbal.displayName }}</a>
                  <div class="muted">{{ describeWait(item.delivery) }}</div>
                </li>
              }
            </ul>
          </section>
        }
        <section aria-labelledby="recent-heading">
          <div class="section-head">
            <h2 id="recent-heading">{{ 'Recently added' | t }}</h2>
            <a routerLink="/collection">{{ 'See the whole collection' | t }}</a>
          </div>
          @if (recent.hasValue()) {
            <cv-cymbal-list [cymbals]="recent.value().items" />
          } @else if (recent.error()) {
            <p class="notice error" role="alert">{{ describeError(recent.error()) }}</p>
          }
        </section>
        <div class="columns">
          <cv-distribution [heading]="'By manufacturer' | t" [rows]="figures.byManufacturer" />
          <cv-distribution [heading]="'By type' | t" [rows]="byType()" />
          @if (bought().length) {
            <section class="panel" aria-labelledby="bought-heading">
              <h2 id="bought-heading">{{ 'Latest acquisitions' | t }}</h2>
              <ul>
                @for (item of bought(); track item.id) {
                  <li>
                    <a [routerLink]="['/cymbals', item.cymbal.id]">{{ item.cymbal.displayName }}</a>
                    <div class="muted">
                      {{ item.acquiredOn | date: 'mediumDate' }}, {{ sourceLabel(item)
                      }}{{
                        item.total ? ', ' + inBoth(item.total, item.reporting.amount).main : ''
                      }}
                    </div>
                  </li>
                }
              </ul>
            </section>
          }
          @if (storage.hasValue() && storage.value().recentlyPlaced.length) {
            <section class="panel" aria-labelledby="moved-heading">
              <h2 id="moved-heading">{{ 'Recently stored' | t }}</h2>
              <ul>
                @for (item of storage.value().recentlyPlaced; track item.cymbal.id) {
                  <li>
                    <a [routerLink]="['/cymbals', item.cymbal.id]">{{ item.cymbal.displayName }}</a>
                    <div class="muted">
                      {{ item.unitName | fromServer }}, {{ item.stackName }},
                      {{ item.placedAt | date: 'mediumDate' }}
                    </div>
                  </li>
                }
              </ul>
            </section>
          }
        </div>
      }
    } @else {
      <p class="muted" role="status">{{ 'Loading…' | t }}</p>
    }
  `,
  styles: `
    dl {
      display: flex;
      flex-wrap: wrap;
      gap: 1rem clamp(2rem, 6vw, 4.5rem);
      margin: 0 0 2.25rem;
    }
    dl + dl {
      margin-top: -1.25rem;
    }
    dl:empty {
      display: none;
    }
    dl div {
      display: flex;
      flex-direction: column-reverse;
    }
    dt {
      color: var(--ink-muted);
    }
    dd {
      margin: 0;
      font-size: clamp(2.25rem, 6vw, 3.25rem);
      font-weight: 700;
      line-height: 1.05;
    }
    .way ul,
    .columns ul {
      margin: 0.75rem 0 0;
      padding: 0;
      list-style: none;
    }
    .way {
      margin-bottom: 2rem;
    }
    .way li,
    .columns li {
      padding: 0.5rem 0;
      border-top: 1px solid var(--line);
      overflow-wrap: anywhere;
    }
    .section-head {
      display: flex;
      flex-wrap: wrap;
      align-items: baseline;
      justify-content: space-between;
      gap: 0.5rem 1rem;
      margin-bottom: 0.9rem;
    }
    .columns {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(min(100%, 20rem), 1fr));
      align-items: start;
      gap: 1.25rem;
      margin-top: 2.25rem;
    }
  `,
})
export class DashboardPage {
  protected readonly describeError = describeError;
  protected readonly summary = httpResource<CollectionSummary>(() => '/api/collection/summary');
  protected readonly storage = httpResource<StorageSummary>(() => '/api/storage/summary');
  protected readonly deliveries = httpResource<OpenDelivery[]>(() => '/api/deliveries');
  protected readonly describeWait = describeWait;
  protected readonly inBoth = inBoth;
  protected readonly sourceLabel = sourceLabel;
  private readonly spending = httpResource<AcquisitionSummary>(() => '/api/acquisitions/summary');
  private readonly acquisitions = httpResource<Acquisition[]>(() => '/api/acquisitions');
  private readonly costStates = computed(() =>
    (this.acquisitions.hasValue() ? this.acquisitions.value() : []).map(
      (each) => each.reporting.state,
    ),
  );
  protected readonly cost = computed(() => {
    const summary = this.spending.hasValue() ? this.spending.value() : null;
    return summary?.reportingCurrency && summary.costKnown
      ? {
          amount: this.total(summary.collectionCost!, summary.reportingCurrency, this.costStates()),
          known: summary.costKnown,
          cymbals: summary.cymbals,
        }
      : null;
  });
  private readonly valuation = httpResource<ValuationSummary>(() => '/api/valuations/summary');
  private readonly valueStates = computed(() =>
    (this.valuation.hasValue() ? this.valuation.value().values : []).map(
      (each) => each.latest.reporting.state,
    ),
  );
  protected readonly value = computed(() => {
    const summary = this.valuation.hasValue() ? this.valuation.value() : null;
    return summary?.reportingCurrency && summary.estimated
      ? {
          amount: this.total(
            summary.collectionValue!,
            summary.reportingCurrency,
            this.valueStates(),
          ),
          known: summary.estimated,
          cymbals: summary.cymbals,
        }
      : null;
  });
  protected readonly bought = computed(() =>
    (this.acquisitions.hasValue() ? this.acquisitions.value() : [])
      .filter((each) => each.acquiredOn)
      .slice(0, 5),
  );
  protected readonly recent = httpResource<Page<CymbalSummary>>(() => '/api/cymbals?size=6');
  protected readonly byType = computed(() =>
    this.summary.hasValue()
      ? this.summary.value().byType.map((row) => ({ ...row, label: CYMBAL_TYPES[row.label] }))
      : [],
  );

  constructor() {
    const reload = () => {
      this.spending.reload();
      this.acquisitions.reload();
      this.valuation.reload();
    };
    reloadWithCurrency(reload);
    effect((onCleanup) => {
      if ([...this.costStates(), ...this.valueStates()].includes('WAITING')) {
        const timer = setInterval(reload, POLL_MILLISECONDS);
        onCleanup(() => clearInterval(timer));
      }
    });
  }

  /** A sum of what is converted so far would look like the whole. */
  private total(amount: number, currency: string, states: string[]): string {
    if (states.includes('WAITING')) {
      return t('Converting…');
    }
    return (states.includes('CONVERTED') ? approximately : formatMoney)({ amount, currency });
  }
}
