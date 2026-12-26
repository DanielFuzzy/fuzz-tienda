import { Component, computed, input, output } from '@angular/core';
import { LocalNumberPipe, TranslatePipe } from '../../../shared/i18n/i18n';
import { Drawer, countCymbals, describeLoad, kilograms } from './drawers.api';

/** The head of a drawer with its load. The case itself goes inside. */
@Component({
  selector: 'cv-drawer-card',
  imports: [TranslatePipe, LocalNumberPipe],
  template: `
    <section [attr.aria-labelledby]="'drawer-' + drawer().number">
      <div class="head">
        <h2 [id]="'drawer-' + drawer().number">
          <button
            type="button"
            [attr.aria-expanded]="open()"
            [attr.aria-controls]="'case-of-' + drawer().number"
            (click)="toggled.emit()"
          >
            <svg viewBox="0 0 24 24" aria-hidden="true">
              <path d="M3 9l3-4h12l3 4v10H3zM3 9h18M9 13h6" />
            </svg>
            {{ 'Drawer {0}' | t: drawer().number }}
            <span class="state" [class.used]="drawer().load.cymbals">{{
              drawer().load.cymbals ? ('In use' | t) : ('drawer|Empty' | t)
            }}</span>
            <span class="count">{{ countCymbals(drawer().load.cymbals) }}</span>
            <svg class="arrow" [class.open]="open()" viewBox="0 0 24 24" aria-hidden="true">
              <path d="M6 9l6 6 6-6" />
            </svg>
          </button>
        </h2>
        <div class="load">
          <p>
            <strong>{{ kilograms(drawer().load.measuredGrams) }}</strong> /
            {{ kilograms(drawer().limitGrams) }}
            <span>{{ share() | number: '1.0-1' }}%</span>
          </p>
          <div class="bar" [class]="drawer().level.toLowerCase()">
            <div [style.width.%]="share() > 100 ? 100 : share()"></div>
          </div>
          <p class="muted">
            {{ describeLoad(drawer().load) }}.
            {{ drawer().limitVerified ? '' : ('Approximate limit, not verified.' | t) }}
          </p>
        </div>
      </div>
      <div [id]="'case-of-' + drawer().number" class="case" [hidden]="!open()">
        @if (open()) {
          <ng-content />
        }
      </div>
    </section>
  `,
  styles: `
    section {
      border: 1px solid var(--line);
      border-radius: 12px;
      background: var(--surface);
    }
    .head {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: 0.25rem 1.5rem;
      padding: 0.75rem 1.25rem;
    }
    h2 {
      flex: 1 1 16rem;
    }
    button {
      display: flex;
      align-items: center;
      gap: 0.75rem;
      width: 100%;
      min-height: 2.75rem;
      padding: 0;
      border: 0;
      background: none;
      font-weight: inherit;
      text-align: left;
    }
    button svg {
      width: 1.75rem;
      flex: none;
      fill: none;
      stroke: currentColor;
      stroke-width: 1.6;
      stroke-linecap: round;
      stroke-linejoin: round;
    }
    .arrow {
      width: 1.4rem !important;
      margin-left: auto;
    }
    .arrow.open {
      transform: rotate(180deg);
    }
    .state {
      padding: 0.15rem 0.7rem;
      border-radius: 99px;
      background: var(--raised);
      font-size: 0.8125rem;
      font-weight: 700;
    }
    .state.used {
      background: #12402a;
      color: #58e28f;
    }
    .count {
      padding: 0.15rem 0.6rem;
      border-radius: 99px;
      background: var(--raised);
      color: var(--ink-muted);
      font-size: 0.8125rem;
      font-weight: 600;
    }
    .count,
    .state {
      white-space: nowrap;
    }
    @media (max-width: 30rem) {
      .state {
        display: none;
      }
    }
    .load {
      flex: 0 1 20rem;
    }
    p {
      margin: 0;
    }
    p span {
      float: right;
      font-weight: 700;
    }
    .muted {
      font-size: 0.8125rem;
    }
    .bar {
      height: 0.6rem;
      margin: 0.25rem 0 0.35rem;
      overflow: hidden;
      border-radius: 99px;
      background: var(--raised);
    }
    .bar div {
      height: 100%;
      border-radius: 99px;
      background: var(--good);
    }
    .bar.medium div {
      background: var(--warn);
    }
    .bar.high div {
      background: var(--high);
    }
    .case {
      padding: 0.25rem 0.75rem 0.9rem;
    }
    .case[hidden] {
      display: none;
    }
  `,
})
export class DrawerCard {
  readonly drawer = input.required<Drawer>();
  readonly open = input(true);
  readonly toggled = output();

  protected readonly kilograms = kilograms;
  protected readonly countCymbals = countCymbals;
  protected readonly describeLoad = describeLoad;
  /** Only what was measured counts against the limit. */
  protected readonly share = computed(
    () => (this.drawer().load.measuredGrams / this.drawer().limitGrams) * 100,
  );
}
