import { httpResource } from '@angular/common/http';
import { DatePipe } from '@angular/common';
import { Component, computed } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { CYMBAL_TYPES, CollectionSummary, CymbalSummary, Page } from '../collection/collection.api';
import { formatMoney } from '../../shared/money';
import { Acquisition, AcquisitionSummary, sourceLabel } from '../acquisitions/acquisitions.api';
import { ScanButton } from '../ingestion/scan-button';
import { StorageSummary } from '../storage/storage.api';
import { ValuationSummary } from '../valuation/valuation.api';
import { CymbalList } from '../collection/cymbal-list';
import { Distribution } from './distribution';

@Component({
  selector: 'cv-dashboard-page',
  imports: [CymbalList, DatePipe, Distribution, RouterLink, ScanButton],
  template: `
    <div class="page-head">
      <h1>Dashboard</h1>
      <div class="actions">
        <cv-scan-button />
        <a class="button" routerLink="/register">Register by hand</a>
      </div>
    </div>
    @if (summary.error(); as error) {
      <p class="notice error" role="alert">
        {{ describeError(error) }}
        <button type="button" class="text-button" (click)="summary.reload()">Try again</button>
      </p>
    } @else if (summary.hasValue()) {
      @let figures = summary.value();
      @if (figures.cymbals === 0) {
        <section class="panel">
          <h2>The vault is empty</h2>
          <p>
            Scan your first cymbal from photos, or register it by hand. It gets its own record, with
            specifications and history.
          </p>
        </section>
      } @else {
        <dl>
          <div>
            <dt>{{ figures.cymbals === 1 ? 'Cymbal' : 'Cymbals' }}</dt>
            <dd>{{ figures.cymbals }}</dd>
          </div>
          <div>
            <dt>{{ figures.manufacturers === 1 ? 'Manufacturer' : 'Manufacturers' }}</dt>
            <dd>{{ figures.manufacturers }}</dd>
          </div>
          <div>
            <dt>Condition not assessed</dt>
            <dd>{{ figures.withoutAssessment }}</dd>
          </div>
          @if (storage.hasValue()) {
            <div>
              <dt>Not stored</dt>
              <dd>{{ storage.value().notStored.length }}</dd>
            </div>
            @if (storage.value().capacity) {
              <div>
                <dt>Stored, with {{ storage.value().capacity }} places in total</dt>
                <dd>{{ storage.value().stored }}</dd>
              </div>
            }
          }
        </dl>
        <dl>
          @if (cost(); as paid) {
            <div>
              <dt>Paid for {{ paid.known }} of {{ paid.cymbals }} cymbals</dt>
              <dd>{{ paid.amount }}</dd>
            </div>
          }
          @if (value(); as worth) {
            <div>
              <dt>Estimated value of {{ worth.known }} of {{ worth.cymbals }} cymbals</dt>
              <dd>{{ worth.amount }}</dd>
            </div>
          }
        </dl>
        <section aria-labelledby="recent-heading">
          <div class="section-head">
            <h2 id="recent-heading">Recently added</h2>
            <a routerLink="/collection">See the whole collection</a>
          </div>
          @if (recent.hasValue()) {
            <cv-cymbal-list [cymbals]="recent.value().items" />
          } @else if (recent.error()) {
            <p class="notice error" role="alert">{{ describeError(recent.error()) }}</p>
          }
        </section>
        <div class="columns">
          <cv-distribution heading="By manufacturer" [rows]="figures.byManufacturer" />
          <cv-distribution heading="By type" [rows]="byType()" />
          @if (bought().length) {
            <section class="panel" aria-labelledby="bought-heading">
              <h2 id="bought-heading">Latest acquisitions</h2>
              <ul>
                @for (item of bought(); track item.id) {
                  <li>
                    <a [routerLink]="['/cymbals', item.cymbal.id]">{{ item.cymbal.displayName }}</a>
                    <div class="muted">
                      {{ item.acquiredOn | date: 'mediumDate' }}, {{ sourceLabel(item)
                      }}{{ item.total ? ', ' + money(item.total) : '' }}
                    </div>
                  </li>
                }
              </ul>
            </section>
          }
          @if (storage.hasValue() && storage.value().recentlyPlaced.length) {
            <section class="panel" aria-labelledby="moved-heading">
              <h2 id="moved-heading">Recently stored</h2>
              <ul>
                @for (item of storage.value().recentlyPlaced; track item.cymbal.id) {
                  <li>
                    <a [routerLink]="['/cymbals', item.cymbal.id]">{{ item.cymbal.displayName }}</a>
                    <div class="muted">
                      {{ item.unitName }}, {{ item.stackName }},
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
      <p class="muted" role="status">Loading…</p>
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
    .columns ul {
      margin: 0.75rem 0 0;
      padding: 0;
      list-style: none;
    }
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
  protected readonly money = formatMoney;
  protected readonly sourceLabel = sourceLabel;
  private readonly spending = httpResource<AcquisitionSummary>(() => '/api/acquisitions/summary');
  private readonly acquisitions = httpResource<Acquisition[]>(() => '/api/acquisitions');
  protected readonly cost = computed(() => {
    const summary = this.spending.hasValue() ? this.spending.value() : null;
    return summary?.reportingCurrency && summary.costKnown
      ? {
          amount: formatMoney({
            amount: summary.collectionCost!,
            currency: summary.reportingCurrency,
          }),
          known: summary.costKnown,
          cymbals: summary.cymbals,
        }
      : null;
  });
  private readonly valuation = httpResource<ValuationSummary>(() => '/api/valuations/summary');
  protected readonly value = computed(() => {
    const summary = this.valuation.hasValue() ? this.valuation.value() : null;
    return summary?.reportingCurrency && summary.estimated
      ? {
          amount: formatMoney({
            amount: summary.collectionValue!,
            currency: summary.reportingCurrency,
          }),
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
}
