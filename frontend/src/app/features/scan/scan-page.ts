import { httpResource } from '@angular/common/http';
import { Component, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { LocalDatePipe, TranslatePipe } from '../../shared/i18n/i18n';
import { OpenBatch } from '../ingestion/batch.api';
import { DraftOverview } from '../ingestion/ingestion.api';
import { MailboxHint } from '../ingestion/mailbox-hint';
import { ScanButton } from '../ingestion/scan-button';
import { ScanNote } from '../ingestion/scan-note';
import { OpenPlan } from '../storage/plans/plans.api';

/** Where cymbals get into the collection, and the way back to what is unfinished. */
@Component({
  selector: 'cv-scan-page',
  imports: [LocalDatePipe, MailboxHint, RouterLink, ScanButton, ScanNote, TranslatePipe],
  template: `
    <div class="page-head">
      <h1>{{ 'Scan cymbals' | t }}</h1>
    </div>
    <section class="panel start">
      <p>
        {{
          'Choose photos of one cymbal or of many, all at once. {0} finds out which cymbals they show and reads their details. You only approve each one.'
            | t: (overview.hasValue() ? overview.value().analyst.name : 'AI')
        }}
      </p>
      @if (overview.hasValue() && !overview.value().analyst.available) {
        <p class="notice">
          {{
            'Reading photos is not set up yet: the vault needs an API key from {0}. Until then you sort the photos and fill in the details yourself.'
              | t: overview.value().analyst.name
          }}
        </p>
      }
      @if (overview.hasValue() && overview.value().analyst.available) {
        <cv-scan-note
          [(note)]="note"
          [(busy)]="speaking"
          [listens]="overview.value().analyst.listens"
        />
      }
      <cv-scan-button [note]="note()" [disabled]="speaking()" />
      <p class="muted">
        {{
          'The whole cymbal, its logo and the bell are enough. A photo on a scale gives the weight too.'
            | t
        }}
      </p>
    </section>

    @if (scans.error() ?? overview.error(); as problem) {
      <p class="notice error" role="alert">{{ describeError(problem) }}</p>
    }
    @if (unfinished()) {
      <section class="panel">
        <h2>{{ 'Continue where you left off' | t }}</h2>
        <ul>
          @for (scan of scans.hasValue() ? scans.value() : []; track scan.id) {
            <li>
              <a [routerLink]="['/scan', scan.id]">{{
                'Scan from {0}' | t: (scan.createdAt | date: 'medium')
              }}</a>
              <span class="muted">
                {{
                  scan.status === 'SORTED'
                    ? ('Cymbals to approve: {0}' | t: scan.cymbals)
                    : ('Photos: {0}' | t: scan.photos)
                }}
              </span>
            </li>
          }
          @for (draft of overview.hasValue() ? overview.value().drafts : []; track draft.id) {
            <li>
              <a [routerLink]="['/register', draft.id]">{{
                draft.subject ?? ('Draft from {0}' | t: (draft.createdAt | date: 'medium'))
              }}</a>
              <span class="muted">
                @if (draft.subject) {
                  {{ 'email from {0}' | t: (draft.createdAt | date: 'medium') }},
                }
                {{ draft.files === 1 ? ('1 file' | t) : ('{0} files' | t: draft.files) }}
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
    @if (overview.hasValue()) {
      <section class="panel">
        <cv-mailbox-hint
          [mailbox]="overview.value().mailbox"
          [analyst]="overview.value().analyst"
        />
      </section>
    }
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
      overflow-wrap: anywhere;
    }
  `,
})
export class ScanPage {
  protected readonly describeError = describeError;
  protected readonly note = signal('');
  protected readonly speaking = signal(false);
  protected readonly overview = httpResource<DraftOverview>(() => '/api/ingestions');
  protected readonly scans = httpResource<OpenBatch[]>(() => '/api/batches');
  protected readonly plans = httpResource<OpenPlan[]>(() => '/api/storage/plans');

  protected unfinished(): boolean {
    return (
      (this.scans.hasValue() && !!this.scans.value().length) ||
      (this.overview.hasValue() && !!this.overview.value().drafts.length)
    );
  }
}
