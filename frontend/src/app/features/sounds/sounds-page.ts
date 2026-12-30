import { httpResource } from '@angular/common/http';
import { Component, computed, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { Disc } from '../../shared/disc';
import { LocalNumberPipe, TranslatePipe } from '../../shared/i18n/i18n';
import { CYMBAL_TYPES } from '../collection/collection.api';
import { Cover } from '../media/media.api';
import { LibraryRow, READINESS, Readiness } from './sounds.api';

/** Which cymbals can be heard already, and what is missing for the others. */
@Component({
  selector: 'cv-sounds-page',
  imports: [Disc, LocalNumberPipe, RouterLink, TranslatePipe],
  template: `
    <header class="page-head">
      <div>
        <h1>{{ 'Sound library' | t }}</h1>
        <p class="muted">{{ 'Every cymbal and what can be heard of it.' | t }}</p>
      </div>
      <a class="button" routerLink="/sounds/setup">{{ 'What to record' | t }}</a>
    </header>
    @if (library.error(); as problem) {
      <p class="notice error" role="alert">{{ describeError(problem) }}</p>
    } @else if (library.hasValue()) {
      <div class="tiles" role="group" [attr.aria-label]="'Show only' | t">
        @for (state of states; track state) {
          <button
            type="button"
            [class]="state"
            [attr.aria-pressed]="only() === state"
            (click)="only.set(only() === state ? null : state)"
          >
            <strong>{{ counts()[state] }}</strong>
            {{ readiness[state] }}
          </button>
        }
      </div>
      <div class="field search">
        <label for="sound-search">{{ 'Search' | t }}</label>
        <input
          id="sound-search"
          type="search"
          [value]="wanted()"
          (input)="wanted.set($any($event.target).value)"
        />
      </div>
      <ul>
        @for (row of shown(); track row.cymbalId) {
          <li>
            <a [routerLink]="['/cymbals', row.cymbalId]" fragment="sounds">
              @if (photos().get(row.cymbalId); as photo) {
                <img [src]="photo" alt="" loading="lazy" />
              } @else {
                <cv-disc [inches]="row.diameterInches ?? 16" />
              }
              <span class="text">
                <strong>{{ row.name }}</strong>
                <span class="muted">
                  {{ types[row.type] }}
                  @if (row.diameterInches) {
                    · {{ row.diameterInches | number }}″
                  }
                </span>
                @if (row.required) {
                  <span class="bar" aria-hidden="true">
                    <i [style.width.%]="(100 * row.approved) / row.required"></i>
                  </span>
                  <span class="muted small">
                    {{ '{0} of {1} approved' | t: row.approved : row.required }}
                    @if (row.waiting) {
                      · {{ '{0} to review' | t: row.waiting }}
                    }
                  </span>
                }
              </span>
              <span class="state" [class]="row.readiness">{{ readiness[row.readiness] }}</span>
            </a>
          </li>
        } @empty {
          <li class="muted">{{ 'No cymbal fits.' | t }}</li>
        }
      </ul>
    } @else {
      <p class="muted" role="status">{{ 'Loading…' | t }}</p>
    }
  `,
  styleUrl: './sounds-page.scss',
})
export class SoundsPage {
  protected readonly describeError = describeError;
  protected readonly readiness = READINESS;
  protected readonly types = CYMBAL_TYPES;
  protected readonly states = Object.keys(READINESS) as Readiness[];

  protected readonly library = httpResource<LibraryRow[]>(() => '/api/sounds');
  protected readonly only = signal<Readiness | null>(null);
  protected readonly wanted = signal('');
  private readonly rows = computed(() => (this.library.hasValue() ? this.library.value() : []));
  protected readonly counts = computed(() => {
    const counts = { NO_RECORDINGS: 0, INCOMPLETE: 0, NEEDS_REVIEW: 0, READY: 0 };
    this.rows().forEach((row) => counts[row.readiness]++);
    return counts;
  });
  protected readonly shown = computed(() => {
    const words = this.wanted().toLowerCase().split(/\s+/).filter(Boolean);
    return this.rows().filter((row) => {
      const text = `${row.name} ${CYMBAL_TYPES[row.type]} ${row.diameterInches}`.toLowerCase();
      return (
        (!this.only() || row.readiness === this.only()) &&
        words.every((word) => text.includes(word))
      );
    });
  });
  private readonly covers = httpResource<Cover[]>(() => {
    const ids = this.rows().map((row) => row.cymbalId);
    return ids.length ? `/api/media/covers?cymbalIds=${ids.join(',')}` : undefined;
  });
  protected readonly photos = computed(
    () =>
      new Map(
        this.covers.hasValue() ? this.covers.value().map((c) => [c.cymbalId, c.thumbnail]) : [],
      ),
  );
}
