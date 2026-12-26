import { Component, computed, input, output } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Stack, StoredCymbal } from './storage.api';
import { TranslatePipe } from '../../shared/i18n/i18n';

/** A stack seen from the side, top cymbal first, with every width to the same scale. */
@Component({
  selector: 'cv-stack-view',
  imports: [TranslatePipe, RouterLink],
  template: `
    @if (rows().length) {
      <ol reversed>
        @for (row of rows(); track row.cymbal.id) {
          <li>
            <span class="side" aria-hidden="true">
              <span class="profile" [style.width.%]="row.width"></span>
            </span>
            <a [routerLink]="['/cymbals', row.cymbal.id]">{{ row.cymbal.displayName }}</a>
            <span class="moves">
              <button
                type="button"
                [disabled]="busy() || row.position === rows().length - 1"
                [attr.aria-label]="'Move {0} up' | t: row.cymbal.displayName"
                (click)="moved.emit({ cymbal: row.cymbal, position: row.position + 1 })"
              >
                ↑
              </button>
              <button
                type="button"
                [disabled]="busy() || row.position === 0"
                [attr.aria-label]="'Move {0} down' | t: row.cymbal.displayName"
                (click)="moved.emit({ cymbal: row.cymbal, position: row.position - 1 })"
              >
                ↓
              </button>
            </span>
          </li>
        }
      </ol>
    } @else {
      <p class="muted">{{ 'Empty. Open a cymbal to find a place for it.' | t }}</p>
    }
  `,
  styles: `
    ol {
      margin: 0;
      padding: 0 0 0.35rem;
      border-bottom: 3px solid var(--field-line);
      list-style: none;
    }
    li {
      display: grid;
      grid-template-columns: minmax(4.5rem, 2fr) minmax(0, 3fr) auto;
      align-items: center;
      gap: 0.9rem;
      min-height: 2.75rem;
    }
    .side {
      display: flex;
      justify-content: center;
    }
    .profile {
      height: 0.6rem;
      border-radius: 50% 50% 2px 2px / 100% 100% 2px 2px;
      background: var(--bronze-bright);
      box-shadow: inset 0 -1px 0 var(--bronze);
    }
    a {
      overflow-wrap: anywhere;
      line-height: 1.3;
    }
    .moves {
      display: flex;
    }
    button {
      width: 2.75rem;
      height: 2.75rem;
      border: 0;
      border-radius: var(--radius);
      background: none;
      font-size: 1.1rem;
    }
    button:hover:not(:disabled) {
      background: var(--ground);
    }
    button:disabled {
      opacity: 0.3;
    }
    p {
      margin: 0;
    }
  `,
})
export class StackView {
  readonly stack = input.required<Stack>();
  readonly busy = input(false);
  /** The position counts from 0 at the bottom. */
  readonly moved = output<{ cymbal: StoredCymbal; position: number }>();

  protected readonly rows = computed(() => {
    const { cymbals, maxDiameterInches } = this.stack();
    const widest = Math.max(24, maxDiameterInches ?? 0, ...cymbals.map((c) => c.diameterInches));
    return cymbals
      .map((cymbal, position) => ({
        cymbal,
        position,
        width: (cymbal.diameterInches / widest) * 100,
      }))
      .reverse();
  });
}
