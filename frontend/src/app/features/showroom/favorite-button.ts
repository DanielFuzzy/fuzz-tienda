import { Component, computed, inject, input } from '@angular/core';
import { TranslatePipe } from '../../shared/i18n/i18n';
import { ShopLists } from './shop-lists';

/** A small heart that keeps a cymbal among the person's favorites, or lets it go again. */
@Component({
  selector: 'cv-favorite-button',
  imports: [TranslatePipe],
  template: `
    <button
      type="button"
      [class.chosen]="chosen()"
      [attr.aria-pressed]="chosen()"
      [attr.aria-label]="
        (chosen() ? 'Remove {0} from favorites' : 'Add {0} to favorites') | t: name()
      "
      [title]="(chosen() ? 'In your favorites' : 'Add to favorites') | t"
      [disabled]="lists.isBusy('favorites', cymbalId())"
      (click)="lists.toggle('favorites', cymbalId()); $event.stopPropagation()"
    >
      <svg viewBox="0 0 24 24" aria-hidden="true">
        <path
          d="M12 20.3l-1.3-1.2C6 14.9 3 12.2 3 8.8 3 6.1 5.1 4 7.8 4c1.5 0 3 .7 4.2 1.9C13.2 4.7 14.7 4 16.2 4 18.9 4 21 6.1 21 8.8c0 3.4-3 6.1-7.7 10.3z"
        />
      </svg>
    </button>
  `,
  styles: `
    :host {
      display: inline-flex;
    }
    button {
      display: grid;
      place-items: center;
      width: 2.75rem;
      height: 2.75rem;
      padding: 0;
      border: 0;
      border-radius: 50%;
      background: color-mix(in srgb, var(--vault) 70%, transparent);
      color: var(--on-vault);

      &:hover:not(:disabled) {
        color: var(--bronze-bright);
      }
      &.chosen {
        color: var(--high-text);
      }
      &:disabled {
        opacity: 1;
      }
    }
    svg {
      width: 1.35rem;
      fill: none;
      stroke: currentColor;
      stroke-width: 1.8;
      stroke-linejoin: round;
    }
    .chosen svg {
      fill: currentColor;
    }
  `,
})
export class FavoriteButton {
  readonly cymbalId = input.required<string>();
  /** For whoever can't see the heart. */
  readonly name = input.required<string>();
  protected readonly lists = inject(ShopLists);
  protected readonly chosen = computed(() => this.lists.favorites().has(this.cymbalId()));
}
