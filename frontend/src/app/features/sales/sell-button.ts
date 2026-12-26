import { httpResource } from '@angular/common/http';
import { Component, computed, inject, input, output, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { TranslatePipe } from '../../shared/i18n/i18n';
import { Listing, SalesApi } from './sales.api';

/** Starts a listing for a cymbal, or leads to the one it already has. */
@Component({
  selector: 'cv-sell-button',
  imports: [RouterLink, TranslatePipe],
  template: `
    @if (listings.hasValue()) {
      @if (current(); as listing) {
        <a class="button" [routerLink]="['/sales', listing.id]">{{ 'Open the listing' | t }}</a>
      } @else {
        <button type="button" class="button" [disabled]="busy()" (click)="start()">
          {{ 'Put up for sale' | t }}
        </button>
      }
    }
  `,
  styles: ':host { display: contents; }',
})
export class SellButton {
  private readonly api = inject(SalesApi);
  private readonly router = inject(Router);

  readonly cymbalId = input.required<string>();
  readonly failed = output<string>();

  protected readonly listings = httpResource<Listing[]>(() => '/api/listings');
  protected readonly current = computed(() =>
    this.listings
      .value()
      ?.find(
        (each) => each.cymbal.id === this.cymbalId() && !['SOLD', 'REMOVED'].includes(each.status),
      ),
  );
  protected readonly busy = signal(false);

  protected async start(): Promise<void> {
    this.busy.set(true);
    try {
      await this.router.navigate(['/sales', await this.api.start(this.cymbalId())]);
    } catch (error) {
      this.failed.emit(describeError(error));
      this.busy.set(false);
    }
  }
}
