import { httpResource } from '@angular/common/http';
import { Component, computed, effect, inject, input, linkedSignal, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { FromServerPipe, TranslatePipe } from '../../shared/i18n/i18n';
import { Batch, BatchApi, isRegistered } from '../ingestion/batch.api';
import { PhotoSorter } from './photo-sorter';
import { SheetList } from './sheet-list';

const POLL_MILLISECONDS = 2000;

/** One batch: first its photos are sorted by cymbal, then every cymbal is checked. */
@Component({
  selector: 'cv-batch-page',
  imports: [FromServerPipe, PhotoSorter, RouterLink, SheetList, TranslatePipe],
  template: `
    <div class="page-head">
      <h1>{{ 'Register several cymbals' | t }}</h1>
    </div>
    @if (error(); as message) {
      <p class="notice error" role="alert">{{ message }}</p>
    }
    @if (shown(); as current) {
      @if (current.failure) {
        <p class="notice error" role="alert">{{ current.failure | fromServer }}</p>
      }
      @switch (current.status) {
        @case ('SORTED') {
          <cv-sheet-list [batch]="current" />
        }
        @case ('FINISHED') {
          <p>{{ 'This batch is finished.' | t }}</p>
          <div class="actions">
            @if (hasPlaces()) {
              <a class="button primary" [routerLink]="['/storage/plans', id()]">{{
                'Put them away' | t
              }}</a>
            }
            <a class="button" routerLink="/collection">{{ 'Collection' | t }}</a>
          </div>
        }
        @case ('DISCARDED') {
          <p>
            {{ 'This batch was discarded.' | t }}
            <a routerLink="/bulk">{{ 'Register several cymbals' | t }}</a>
          </p>
        }
        @default {
          <cv-photo-sorter [batch]="current" (changed)="batch.reload()" />
        }
      }
      @if (current.status !== 'FINISHED' && current.status !== 'DISCARDED') {
        <div class="actions discard">
          @if (discarding()) {
            <span>{{ 'Discard everything that is not registered yet, with its photos?' | t }}</span>
            <button type="button" class="button danger" [disabled]="busy()" (click)="discard()">
              {{ 'Discard the batch' | t }}
            </button>
            <button type="button" class="button" (click)="discarding.set(false)">
              {{ 'Keep it' | t }}
            </button>
          } @else {
            <button type="button" class="text-button" (click)="discarding.set(true)">
              {{ 'Discard the batch' | t }}
            </button>
          }
        </div>
      }
    } @else if (batch.error()) {
      <p class="notice error" role="alert">{{ describeError(batch.error()) }}</p>
      <a routerLink="/bulk">{{ 'Register several cymbals' | t }}</a>
    } @else {
      <p class="muted" role="status">{{ 'Loading…' | t }}</p>
    }
  `,
  styles: `
    .discard {
      margin-top: 2rem;
    }
  `,
})
export class BatchPage {
  private readonly api = inject(BatchApi);
  private readonly router = inject(Router);

  readonly id = input.required<string>();

  protected readonly describeError = describeError;
  protected readonly batch = httpResource<Batch>(() => `/api/batches/${this.id()}`);
  /** Kept while a fresh answer is on its way, so that nothing is lost in between. */
  protected readonly shown = linkedSignal<Batch | undefined, Batch | undefined>({
    source: () => (this.batch.hasValue() ? this.batch.value() : undefined),
    computation: (now, before) => now ?? before?.value,
  });
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly discarding = signal(false);
  /** What is still on its way has no planned place. */
  protected readonly hasPlaces = computed(
    () =>
      !!this.shown()?.drafts.some(
        (each) => isRegistered(each) && each.sheet && !each.sheet.onItsWay,
      ),
  );
  private readonly working = computed(
    () =>
      this.shown()?.status === 'GROUPING' ||
      !!this.shown()?.drafts.some((each) => each.status === 'ANALYZING'),
  );

  constructor() {
    effect((onCleanup) => {
      if (this.working()) {
        const timer = setInterval(() => this.batch.reload(), POLL_MILLISECONDS);
        onCleanup(() => clearInterval(timer));
      }
    });
  }

  protected async discard(): Promise<void> {
    this.busy.set(true);
    try {
      await this.api.discard(this.id());
      await this.router.navigate(['/bulk']);
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
    }
  }
}
