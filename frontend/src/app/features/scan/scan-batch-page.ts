import { httpResource } from '@angular/common/http';
import { Component, computed, effect, inject, input, linkedSignal, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { FromServerPipe, TranslatePipe } from '../../shared/i18n/i18n';
import { Batch, BatchApi, isRegistered } from '../ingestion/batch.api';
import { ScanButton } from '../ingestion/scan-button';
import { WaitingPrices } from '../pricing/waiting-prices';
import { PhotoSorter } from './photo-sorter';
import { ScanIntake } from './scan-intake';
import { ScanQueue } from './scan-queue';

const POLL_MILLISECONDS = 1500;

/** One scan: the photos go up, the analyst reads them, and the owner approves cymbal by cymbal. */
@Component({
  selector: 'cv-scan-batch-page',
  imports: [
    FromServerPipe,
    PhotoSorter,
    RouterLink,
    ScanButton,
    ScanIntake,
    ScanQueue,
    TranslatePipe,
    WaitingPrices,
  ],
  template: `
    @if (shown(); as current) {
      @switch (current.status) {
        @case ('SORTED') {
          <h1 class="visually-hidden">{{ 'Scan cymbals' | t }}</h1>
          @if (current.note) {
            <p class="muted note">{{ 'Your note for this scan:' | t }} “{{ current.note }}”</p>
          }
          <cv-scan-queue [batch]="current" (changed)="refresh()" />
        }
        @case ('FINISHED') {
          <section class="panel" role="status">
            <h1>
              {{
                registered().length === 1
                  ? ('The cymbal is registered' | t)
                  : ('All {0} cymbals are registered' | t: registered().length)
              }}
            </h1>
            <ul>
              @for (each of registered(); track each.id) {
                <li>
                  <a [routerLink]="['/cymbals', each.cymbalId]">{{ each.name }}</a>
                </li>
              }
            </ul>
            <div class="actions">
              @if (hasPlaces()) {
                <a class="button primary" [routerLink]="['/storage/plans', id()]">{{
                  'See where they go' | t
                }}</a>
              }
              <a class="button" routerLink="/collection">{{ 'Collection' | t }}</a>
              <cv-scan-button />
            </div>
          </section>
          <cv-waiting-prices [cymbals]="registeredCymbals()" />
        }
        @case ('DISCARDED') {
          <p>{{ 'This scan was discarded.' | t }}</p>
          <cv-scan-button />
        }
        @default {
          <div class="page-head">
            <h1>{{ 'Scan cymbals' | t }}</h1>
          </div>
          @if (current.failure) {
            <p class="notice error" role="alert">{{ current.failure | fromServer }}</p>
          }
          @if (byHand() || !current.analyst.available) {
            <cv-photo-sorter [batch]="current" (changed)="refresh()" />
          } @else {
            <cv-scan-intake [batch]="current" (changed)="refresh()" (byHand)="byHand.set(true)" />
          }
        }
      }
      @if (error(); as message) {
        <p class="notice error" role="alert">{{ message }}</p>
      }
      @if (current.status !== 'FINISHED' && current.status !== 'DISCARDED') {
        <div class="actions discard">
          @if (discarding()) {
            <span>{{ 'Discard everything that is not registered yet, with its photos?' | t }}</span>
            <button type="button" class="button danger" [disabled]="busy()" (click)="discard()">
              {{ 'Discard the scan' | t }}
            </button>
            <button type="button" class="button" (click)="discarding.set(false)">
              {{ 'Keep it' | t }}
            </button>
          } @else {
            <button type="button" class="text-button" (click)="discarding.set(true)">
              {{ 'Discard the scan' | t }}
            </button>
          }
        </div>
      }
    } @else if (batch.error()) {
      <p class="notice error" role="alert">{{ describeError(batch.error()) }}</p>
      <a routerLink="/scan">{{ 'Scan cymbals' | t }}</a>
    } @else {
      <p class="muted" role="status">{{ 'Loading…' | t }}</p>
    }
  `,
  styles: `
    .panel h1 {
      margin: 0 0 1rem;
    }
    .note {
      overflow-wrap: anywhere;
    }
    .discard {
      margin-top: 2rem;
    }
  `,
})
export class ScanBatchPage {
  private readonly api = inject(BatchApi);
  private readonly router = inject(Router);

  readonly id = input.required<string>();

  protected readonly describeError = describeError;
  protected readonly batch = httpResource<Batch>(() => `/api/batches/${this.id()}`);
  /** Kept while a fresh answer is on its way, so that nothing is lost in between. */
  protected readonly shown = linkedSignal<Batch | undefined, Batch | undefined>({
    source: () => (this.batch.hasValue() ? this.batch.value() : undefined),
    computation: (now, before) => now ?? (before?.value?.id === this.id() ? before.value : now),
  });
  protected readonly byHand = linkedSignal({ source: this.id, computation: () => false });
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly discarding = signal(false);
  protected readonly registered = computed(() => this.shown()?.drafts.filter(isRegistered) ?? []);
  protected readonly registeredCymbals = computed(() =>
    this.registered().flatMap((each) => each.cymbalId ?? []),
  );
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

  /** Something changed while an answer from before that was still on its way. */
  private readonly outdated = signal(false);

  constructor() {
    effect(() => {
      if (this.outdated() && !this.batch.isLoading()) {
        this.outdated.set(false);
        this.batch.reload();
      }
    });
    effect((onCleanup) => {
      if (this.working()) {
        const timer = setInterval(() => this.batch.reload(), POLL_MILLISECONDS);
        onCleanup(() => clearInterval(timer));
      }
    });
  }

  /** An answer that is on its way can be older than the change, and would stay for good. */
  protected refresh(): void {
    this.outdated.set(!this.batch.reload());
  }

  protected async discard(): Promise<void> {
    this.busy.set(true);
    try {
      await this.api.discard(this.id());
      await this.router.navigate(['/scan']);
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
    }
  }
}
