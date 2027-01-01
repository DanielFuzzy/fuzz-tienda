import { httpResource } from '@angular/common/http';
import { Component, computed, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { TranslatePipe } from '../../shared/i18n/i18n';
import { Disc } from '../../shared/disc';
import { AvailabilityBadge } from './availability-badge';
import { CartButton } from './cart-button';
import { FavoriteButton } from './favorite-button';
import { Exhibit, captionOf, countOf, nameOf, pictureOf, priceOf } from './showroom.api';
import { ShopCurrency, pricedIn } from './shop-currency';
import { REASONS, ShopLists } from './shop-lists';

/**
 * The cymbals that a person has kept with the heart. What is no longer on show stays in the list,
 * without anything about it, until it is taken out.
 */
@Component({
  selector: 'cv-favorites-page',
  imports: [AvailabilityBadge, CartButton, Disc, FavoriteButton, RouterLink, TranslatePipe],
  template: `
    <p>
      <a routerLink="/catalogo/platillos">← {{ 'Back to the collection' | t }}</a>
    </p>
    <div class="page-head">
      <div>
        <h1>{{ 'My favorites' | t }}</h1>
        <p class="muted">{{ 'The cymbals you marked with the heart.' | t }}</p>
      </div>
    </div>
    @if (lists.signedIn() === false) {
      <div class="empty notice">
        <p>{{ 'Sign in to keep your favorite cymbals here.' | t }}</p>
        <a
          class="button primary"
          routerLink="/login"
          [queryParams]="{ returnTo: '/catalogo/favoritos', para: reason }"
          >{{ 'Sign in' | t }}</a
        >
      </div>
    } @else if (exhibits.error(); as problem) {
      <p class="notice error" role="alert">
        {{ describeError(problem) }}
        <button type="button" class="text-button" (click)="exhibits.reload()">
          {{ 'Try again' | t }}
        </button>
      </p>
    } @else if (lists.signedIn() === null || !exhibits.hasValue()) {
      <p class="muted" role="status">{{ 'Loading…' | t }}</p>
    } @else if (!entries().length) {
      <div class="empty notice">
        <p>{{ 'Nothing here yet. Tap the heart on a cymbal to keep it here.' | t }}</p>
        <a class="button" routerLink="/catalogo/platillos">{{ 'Go to the collection' | t }}</a>
      </div>
    } @else {
      @if (lists.error()) {
        <p class="notice error" role="alert">{{ 'Something went wrong. Try again.' | t }}</p>
      }
      <p class="muted" role="status">{{ countOf(entries().length) }}</p>
      <ul class="items">
        @for (entry of entries(); track entry.id) {
          @if (entry.exhibit; as one) {
            <li>
              <a
                class="picture"
                [routerLink]="['/catalogo', one.id]"
                tabindex="-1"
                aria-hidden="true"
              >
                @if (pictureOf(one); as picture) {
                  <img [class.photo]="!one.cutOut" [src]="picture" alt="" loading="lazy" />
                } @else {
                  <cv-disc [inches]="one.diameterInches" />
                }
              </a>
              <div class="about">
                <a [routerLink]="['/catalogo', one.id]">{{ nameOf(one) }}</a>
                <p class="muted">{{ captionOf(one) }}</p>
                <cv-availability-badge [availability]="one.availability" />
              </div>
              <div class="side">
                @if (priceOf(one); as price) {
                  <strong>{{ price }}</strong>
                }
                <cv-favorite-button [cymbalId]="one.id" [name]="nameOf(one)" />
                <cv-cart-button [cymbalId]="one.id" [availability]="one.availability" />
              </div>
            </li>
          } @else {
            <li class="gone">
              <p class="muted">{{ 'This cymbal is no longer on show.' | t }}</p>
              <button
                type="button"
                class="text-button"
                (click)="lists.remove('favorites', entry.id)"
              >
                {{ 'Remove' | t }}
              </button>
            </li>
          }
        }
      </ul>
    }
  `,
  styleUrl: './shop-list-items.scss',
})
export class FavoritesPage {
  protected readonly lists = inject(ShopLists);
  private readonly currency = inject(ShopCurrency);

  protected readonly reason = REASONS.favorites;
  protected readonly describeError = describeError;
  protected readonly nameOf = nameOf;
  protected readonly captionOf = captionOf;
  protected readonly priceOf = priceOf;
  protected readonly pictureOf = pictureOf;
  protected readonly countOf = countOf;

  protected readonly exhibits = httpResource<Exhibit[]>(() =>
    this.lists.signedIn() ? '/api/showroom/cymbals' : undefined,
  );

  /** In the order they were kept, newest first. */
  protected readonly entries = computed(() => {
    const shown = new Map(
      (this.exhibits.hasValue() ? this.exhibits.value() : []).map((each) => [each.id, each]),
    );
    const code = this.currency.code();
    return [...this.lists.favorites()].map((id) => {
      const exhibit = shown.get(id);
      return { id, exhibit: exhibit ? pricedIn(exhibit, code) : null };
    });
  });

  constructor() {
    void this.lists.load();
  }
}
