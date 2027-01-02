import { httpResource } from '@angular/common/http';
import { Component, computed, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { LocalDatePipe, TranslatePipe } from '../../shared/i18n/i18n';
import { formatMoney } from '../../shared/money';
import { ImportView, STEP_NAMES, WAITING_FOR } from './imports.api';

/** What was bought in the United States. Where the owner has to do something comes first. */
@Component({
  selector: 'cv-import-list',
  imports: [LocalDatePipe, RouterLink, TranslatePipe],
  template: `
    <section aria-labelledby="imports-heading">
      <div class="head">
        <h2 id="imports-heading">{{ 'From the United States, through Laredo' | t }}</h2>
        <a class="button" routerLink="/imports/new">{{ 'Follow a purchase' | t }}</a>
      </div>
      @if (imports.error(); as problem) {
        <p class="notice error" role="alert">{{ describeError(problem) }}</p>
      } @else if (imports.hasValue()) {
        <ul>
          @for (one of shown(); track one.id) {
            <li class="panel">
              <div>
                <a [routerLink]="['/imports', one.id]">{{ one.name }}</a>
                <p>
                  {{ names[one.step] }} ·
                  {{ one.steps[one.steps.length - 1].on | date: 'd MMM y' }}
                </p>
                @if (one.answerBy; as day) {
                  <p class="muted">
                    {{ 'Estafeta keeps it until {0} at most' | t: (day | date: 'd MMM y') }}
                  </p>
                }
              </div>
              <div class="side">
                <span class="turn" [class.mine]="one.waitingFor === 'OWNER'">
                  {{ one.cancellation ? ('Cancelled' | t) : waiting[one.waitingFor] }}
                </span>
                <span>
                  {{ total(one) }}
                  @if (!one.paid.complete) {
                    <small class="muted">{{ 'paid so far' | t }}</small>
                  }
                </span>
              </div>
            </li>
          } @empty {
            <li class="muted">
              {{ 'Nothing here. After buying on eBay, follow the purchase step by step.' | t }}
            </li>
          }
        </ul>
        @if (closed(); as count) {
          <button type="button" class="text-button" (click)="all.set(!all())">
            {{
              (all() ? 'Only what is on its way' : 'Also finished and cancelled: {0}') | t: count
            }}
          </button>
        }
      } @else {
        <p class="muted" role="status">{{ 'Loading…' | t }}</p>
      }
    </section>
  `,
  styles: `
    section {
      margin-bottom: 2rem;
    }
    .head,
    li.panel {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: 0.75rem 1.5rem;
    }
    h2,
    p {
      margin: 0;
    }
    ul {
      display: grid;
      gap: 0.75rem;
      margin: 1rem 0 0;
      padding: 0;
      list-style: none;
    }
    li a {
      font-weight: 600;
      overflow-wrap: anywhere;
    }
    .side {
      display: grid;
      gap: 0.25rem;
      justify-items: end;
    }
    @media (max-width: 40rem) {
      .side {
        justify-items: start;
      }
    }
    .turn {
      color: var(--ink-muted);
    }
    .turn.mine {
      padding: 0.15rem 0.6rem;
      border-radius: var(--radius);
      background: var(--bronze-wash);
      color: var(--ink);
      font-weight: 600;
    }
  `,
})
export class ImportList {
  protected readonly describeError = describeError;
  protected readonly names = STEP_NAMES;
  protected readonly waiting = WAITING_FOR;
  protected readonly imports = httpResource<ImportView[]>(() => '/api/imports');
  protected readonly all = signal(false);

  private readonly list = computed(() => (this.imports.hasValue() ? this.imports.value() : []));
  protected readonly closed = computed(() => this.list().filter((each) => !each.open).length);
  protected readonly shown = computed(() => {
    const rank = (one: ImportView) => (!one.open ? 2 : one.waitingFor === 'OWNER' ? 0 : 1);
    return this.list()
      .filter((each) => each.open || this.all())
      .sort((a, b) => rank(a) - rank(b));
  });

  protected total(one: ImportView): string {
    return one.paid.total === null ? '–' : formatMoney({ amount: one.paid.total, currency: 'USD' });
  }
}
