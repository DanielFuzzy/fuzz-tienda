import { httpResource } from '@angular/common/http';
import { Component, computed, inject, input, linkedSignal, output, signal } from '@angular/core';
import { describeError } from '../../core/api/problem';
import { TranslatePipe, t } from '../../shared/i18n/i18n';
import {
  Batch,
  BatchApi,
  BatchDraft,
  isBeingRead,
  isDiscarded,
  isReady,
  isRegistered,
} from '../ingestion/batch.api';
import { MediaItem } from '../media/media.api';
import { PhotoMover, Target } from './photo-mover';
import { ScanCard } from './scan-card';

/**
 * One cymbal after the other, like cards. The owner can approve those that have been read while the
 * others are still being read.
 */
@Component({
  selector: 'cv-scan-queue',
  imports: [PhotoMover, ScanCard, TranslatePipe],
  template: `
    <nav class="queue" [attr.aria-label]="'Cymbals of this scan' | t">
      <button
        type="button"
        class="button arrow"
        [attr.aria-label]="'Previous cymbal' | t"
        [disabled]="!position()"
        (click)="show(position() - 1)"
      >
        ‹
      </button>
      <strong class="count"
        >{{ current() ? position() + 1 : cards().length }} / {{ cards().length }}</strong
      >
      <button
        type="button"
        class="button arrow"
        [attr.aria-label]="'Next cymbal' | t"
        [disabled]="!current() || position() === cards().length - 1"
        (click)="show(position() + 1)"
      >
        ›
      </button>
      <ol>
        @for (card of cards(); track card.id) {
          <li>
            <button
              type="button"
              [class]="'dot ' + stateOf(card)"
              [attr.aria-current]="card.id === current()?.id ? 'step' : null"
              [attr.aria-label]="'Cymbal {0}: {1}' | t: $index + 1 : describe(card)"
              (click)="show($index)"
            >
              {{ stateOf(card) === 'done' ? '✓' : $index + 1 }}
            </button>
          </li>
        }
      </ol>
      <span class="muted" role="status">{{ summary() }}</span>
    </nav>

    @for (card of only(); track card.id + card.status + card.version) {
      <cv-scan-card
        [batch]="batch()"
        [draft]="card"
        [number]="position() + 1"
        [targets]="othersThan(card)"
        (settled)="goOn(card)"
        (changed)="changed.emit()"
      />
    } @empty {
      <p class="panel" role="status">{{ 'Every cymbal of this scan is approved.' | t }}</p>
    }

    @if (left().length) {
      <section class="panel left" aria-labelledby="left-heading">
        <h2 id="left-heading">
          {{ 'Photos that belong to no cymbal yet: {0}' | t: left().length }}
        </h2>
        <cv-photo-mover
          [batch]="batch().id"
          [photos]="left()"
          [targets]="targets()"
          (changed)="refresh()"
        />
        <button type="button" class="text-button" [disabled]="busy()" (click)="drop()">
          {{ 'Delete all of them, they are not needed' | t }}
        </button>
        @if (error(); as message) {
          <p class="notice error" role="alert">{{ message }}</p>
        }
      </section>
    }
  `,
  styles: `
    .queue {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 0.5rem 0.75rem;
      margin-bottom: 1rem;
    }
    .arrow {
      min-width: 2.75rem;
      font-size: 1.5rem;
      line-height: 1;
    }
    .count {
      min-width: 3.5rem;
      font-size: 1.25rem;
      font-variant-numeric: tabular-nums;
      text-align: center;
    }
    ol {
      display: flex;
      flex-wrap: wrap;
      gap: 0.35rem;
      margin: 0;
      padding: 0;
      list-style: none;
    }
    .dot {
      width: 2.25rem;
      height: 2.25rem;
      padding: 0;
      border: 2px solid var(--field-line);
      border-radius: 50%;
      background: var(--surface);
      color: var(--ink);
      font: inherit;
      font-size: 0.875rem;
      cursor: pointer;
    }
    .ready {
      border-color: var(--bronze-bright);
    }
    .reading {
      border-style: dashed;
      color: var(--ink-muted);
    }
    .done {
      border-color: var(--good);
      color: var(--good);
    }
    .dot[aria-current] {
      box-shadow: 0 0 0 3px var(--violet-bright);
    }
    .left {
      margin-top: 1.25rem;
    }
    h2 {
      margin-top: 0;
    }
  `,
})
export class ScanQueue {
  private readonly api = inject(BatchApi);

  readonly batch = input.required<Batch>();
  /** The batch has to be read again. */
  readonly changed = output<void>();

  protected readonly cards = computed(() =>
    this.batch().drafts.filter((each) => !isDiscarded(each)),
  );
  /** The cymbal that was dealt with a moment ago, until the batch says so itself. */
  private readonly settled = signal<BatchDraft | null>(null);
  /** Whether the owner went there on purpose. Otherwise a cymbal that is ready comes first. */
  private readonly chosen = signal(false);

  private readonly shownId = linkedSignal<BatchDraft[], string | null>({
    source: this.cards,
    computation: (cards, before) => {
      const same = cards.find((each) => each.id === before?.value);
      return same && (this.chosen() || isReady(same)) ? same.id : this.next(cards, before?.value);
    },
  });
  protected readonly current = computed(() =>
    this.cards().find((each) => each.id === this.shownId()),
  );
  protected readonly only = computed(() => (this.current() ? [this.current()!] : []));
  protected readonly position = computed(() =>
    this.cards().findIndex((each) => each.id === this.shownId()),
  );
  protected readonly targets = computed(() =>
    this.cards().flatMap((each, i) =>
      isReady(each) ? [{ id: each.id, label: t('cymbal {0}', i + 1) }] : [],
    ),
  );
  protected readonly summary = computed(() => {
    const count = (state: string) =>
      this.cards().filter((each) => this.stateOf(each) === state).length;
    const [reading, ready] = [count('reading'), count('ready')];
    return [
      ready ? t('to approve: {0}', ready) : '',
      reading ? t('still being read: {0}', reading) : '',
    ]
      .filter(Boolean)
      .join(' · ');
  });

  /** Every answer about the batch brings new objects, and those must not load this again. */
  private readonly id = computed(() => this.batch().id);
  private readonly files = httpResource<MediaItem[]>(() => `/api/ingestions/${this.id()}/files`);
  protected readonly left = linkedSignal<MediaItem[] | undefined, MediaItem[]>({
    source: () => (this.files.hasValue() ? this.files.value() : undefined),
    computation: (now, before) => now ?? before?.value ?? [],
  });
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected stateOf(card: BatchDraft): 'done' | 'reading' | 'ready' {
    return isRegistered(card) ? 'done' : isBeingRead(card) ? 'reading' : 'ready';
  }

  protected describe(card: BatchDraft): string {
    return {
      done: t('approved'),
      reading: t('being read'),
      ready: t('waits for you'),
    }[this.stateOf(card)];
  }

  protected othersThan(card: BatchDraft): Target[] {
    return this.targets().filter((each) => each.id !== card.id);
  }

  protected show(position: number): void {
    this.chosen.set(true);
    this.shownId.set(this.cards()[position].id);
  }

  /** The next one comes at once, while the vault is still busy with this one. */
  protected goOn(card: BatchDraft): void {
    this.settled.set(card);
    this.chosen.set(false);
    this.shownId.set(this.next(this.cards(), card.id));
    this.changed.emit();
  }

  private isSettled(card: BatchDraft): boolean {
    const settled = this.settled();
    return card.id === settled?.id && card.version === settled.version;
  }

  /**
   * The next one that can be approved, from here on and then from the start. While there is none, the
   * one on the screen stays, or it would be another one with every answer about the batch.
   */
  private next(cards: BatchDraft[], from: string | null | undefined): string | null {
    const here = cards.findIndex((each) => each.id === from) + 1;
    const others = [...cards.slice(here), ...cards.slice(0, here)];
    const ready = others.find((each) => isReady(each) && !this.isSettled(each));
    const same = cards.find((each) => each.id === from && isBeingRead(each));
    return (ready ?? same ?? others.find((each) => !isRegistered(each)))?.id ?? null;
  }

  protected refresh(): void {
    this.files.reload();
    this.changed.emit();
  }

  protected async drop(): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await this.api.dropLeftPhotos(this.batch().id);
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
      this.refresh();
    }
  }
}
