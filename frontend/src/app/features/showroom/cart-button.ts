import { Component, computed, inject, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TranslatePipe } from '../../shared/i18n/i18n';
import { Availability } from './showroom.api';
import { ShopLists } from './shop-lists';

/**
 * Puts a cymbal that can be bought into the cart. Once it is there, it leads to the cart. What can't
 * be bought gets no button at all.
 */
@Component({
  selector: 'cv-cart-button',
  imports: [RouterLink, TranslatePipe],
  template: `
    @if (availability() === 'AVAILABLE_FOR_PURCHASE') {
      @if (inCart()) {
        <a class="button" routerLink="/catalogo/carrito">
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M5 12.5l4.5 4.5L19 7.5" /></svg>
          {{ 'In your cart · See the cart' | t }}
        </a>
      } @else {
        <button
          type="button"
          class="button primary"
          [disabled]="lists.isBusy('cart', cymbalId())"
          (click)="lists.add('cart', cymbalId())"
        >
          <svg viewBox="0 0 24 24" aria-hidden="true">
            <path d="M3 4h2.2l2.4 11h10.6l2-8H6.5" />
            <circle cx="9" cy="19.5" r="1.3" />
            <circle cx="17" cy="19.5" r="1.3" />
          </svg>
          {{ 'Add to cart' | t }}
        </button>
      }
    }
  `,
  styles: `
    :host {
      display: contents;
    }
    .button {
      gap: 0.5rem;
    }
    svg {
      width: 1.25rem;
      fill: none;
      stroke: currentColor;
      stroke-width: 1.8;
      stroke-linecap: round;
      stroke-linejoin: round;
    }
  `,
})
export class CartButton {
  readonly cymbalId = input.required<string>();
  readonly availability = input.required<Availability>();
  protected readonly lists = inject(ShopLists);
  protected readonly inCart = computed(() => this.lists.inCart().has(this.cymbalId()));
}
