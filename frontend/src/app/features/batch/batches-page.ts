import { httpResource } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { LocalDatePipe, TranslatePipe } from '../../shared/i18n/i18n';
import { BatchApi, OpenBatch } from '../ingestion/batch.api';
import { PendingScan } from '../ingestion/pending-scan';
import { PICTURE_FILES } from '../media/media.api';
import { OpenPlan } from '../storage/plans/plans.api';

/** Starts the registration of several cymbals, and leads back to what is unfinished. */
@Component({
  selector: 'cv-batches-page',
  imports: [LocalDatePipe, RouterLink, TranslatePipe],
  template: `
    <div class="page-head">
      <h1>{{ 'Register several cymbals' | t }}</h1>
    </div>
    <section class="panel start">
      <p>
        {{
          'Choose the photos of all of them at once. Then sort them by cymbal, check each one, and the app finds a place for all of them together.'
            | t
        }}
      </p>
      <label class="button primary" [class.busy]="busy()">
        {{ busy() ? ('Opening…' | t) : ('Choose photos' | t) }}
        <input
          #photos
          type="file"
          multiple
          class="visually-hidden"
          [accept]="pictureFiles"
          [disabled]="busy()"
          (change)="start(photos)"
        />
      </label>
      @if (error(); as message) {
        <p class="notice error" role="alert">{{ message }}</p>
      }
    </section>

    @if (batches.error(); as problem) {
      <p class="notice error" role="alert">{{ describeError(problem) }}</p>
    }
    @if (batches.hasValue() && batches.value().length) {
      <section class="panel">
        <h2>{{ 'Continue where you left off' | t }}</h2>
        <ul>
          @for (batch of batches.value(); track batch.id) {
            <li>
              <a [routerLink]="['/bulk', batch.id]">{{
                'Started {0}' | t: (batch.createdAt | date: 'medium')
              }}</a>
              <span class="muted">
                {{
                  batch.status === 'SORTED'
                    ? ('Cymbals to check and register: {0}' | t: batch.cymbals)
                    : ('Photos to sort: {0}' | t: batch.photos)
                }}
              </span>
            </li>
          }
        </ul>
      </section>
    }
    @if (plans.hasValue() && plans.value().length) {
      <section class="panel">
        <h2>{{ 'Still to be put away' | t }}</h2>
        <ul>
          @for (plan of plans.value(); track plan.id) {
            <li>
              <a [routerLink]="['/storage/plans', plan.id]">{{
                'Cymbals to put away: {0}' | t: plan.waiting
              }}</a>
              <span class="muted">{{ plan.createdAt | date: 'medium' }}</span>
            </li>
          }
        </ul>
      </section>
    }
    <p>
      <a routerLink="/register">{{ 'Register just one cymbal' | t }}</a>
    </p>
  `,
  styles: `
    section {
      margin-bottom: 1.25rem;
    }
    .start {
      display: grid;
      justify-items: start;
      gap: 1rem;
    }
    p {
      max-width: 44rem;
      margin: 0;
    }
    label {
      cursor: pointer;
    }
    label:focus-within {
      outline: 3px solid var(--bronze-bright);
      outline-offset: 2px;
    }
    .busy {
      opacity: 0.6;
    }
    ul {
      margin: 0.5rem 0 0;
      padding: 0;
      list-style: none;
    }
    li {
      display: flex;
      flex-wrap: wrap;
      gap: 0.25rem 1rem;
      padding: 0.5rem 0;
    }
  `,
})
export class BatchesPage {
  private readonly api = inject(BatchApi);
  private readonly pending = inject(PendingScan);
  private readonly router = inject(Router);

  protected readonly pictureFiles = PICTURE_FILES;
  protected readonly describeError = describeError;
  protected readonly batches = httpResource<OpenBatch[]>(() => '/api/batches');
  protected readonly plans = httpResource<OpenPlan[]>(() => '/api/storage/plans');
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected async start(field: HTMLInputElement): Promise<void> {
    const photos = [...(field.files ?? [])];
    field.value = '';
    if (!photos.length) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      const batch = await this.api.start();
      this.pending.put(batch, photos);
      await this.router.navigate(['/bulk', batch]);
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
    }
  }
}
