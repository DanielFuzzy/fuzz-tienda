import { httpResource } from '@angular/common/http';
import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { TranslatePipe } from '../../shared/i18n/i18n';
import { OpenDelivery } from './deliveries.api';
import { DeliveryCard } from './delivery-card';
import { ImportList } from '../imports/import-list';

/** Everything that was bought and is not here yet. What is late or due comes first. */
@Component({
  selector: 'cv-deliveries-page',
  imports: [DeliveryCard, ImportList, RouterLink, TranslatePipe],
  template: `
    <div class="page-head">
      <h1>{{ 'On their way' | t }}</h1>
      <a class="button" routerLink="/scan">{{ 'Scan cymbals' | t }}</a>
    </div>
    <cv-import-list />
    <h2>{{ 'Cymbals that are registered already' | t }}</h2>
    @if (deliveries.error(); as problem) {
      <p class="notice error" role="alert">{{ describeError(problem) }}</p>
    } @else if (deliveries.hasValue()) {
      <div class="cards">
        @for (item of deliveries.value(); track item.acquisitionId) {
          <cv-delivery-card [open]="item" [named]="true" (changed)="deliveries.reload()" />
        } @empty {
          <section class="panel">
            <h2>{{ 'Nothing is on its way' | t }}</h2>
            <p>
              {{
                'When you register a purchase that has not arrived, it waits here with its days.'
                  | t
              }}
            </p>
          </section>
        }
      </div>
    } @else {
      <p class="muted" role="status">{{ 'Loading…' | t }}</p>
    }
  `,
  styles: `
    .cards {
      display: grid;
      gap: 1rem;
    }
  `,
})
export class DeliveriesPage {
  protected readonly describeError = describeError;
  protected readonly deliveries = httpResource<OpenDelivery[]>(() => '/api/deliveries');
}
