import { httpResource } from '@angular/common/http';
import { Component, inject, input, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { DraftOverview, IngestionApi } from './ingestion.api';
import { ScanButton } from './scan-button';
import { MailboxHint } from './mailbox-hint';
import { LocalDatePipe, TranslatePipe } from '../../shared/i18n/i18n';

/** Offers to begin with files, and to continue what was interrupted. */
@Component({
  selector: 'cv-draft-starter',
  imports: [TranslatePipe, LocalDatePipe, MailboxHint, RouterLink, ScanButton],
  template: `
    <section class="panel" aria-labelledby="starter-heading">
      <div>
        <h2 id="starter-heading">{{ 'Scan it from photos' | t }}</h2>
        <p class="muted">
          @if (overview.hasValue() && !overview.value().analyst.available) {
            {{
              'Reading details from photos is not set up yet: the vault needs an API key from {0}. Until then your photos are saved with the cymbal, and you fill in the form.'
                | t: overview.value().analyst.name
            }}
          } @else {
            {{
              'Take or choose photos of the whole cymbal, its logo and the bell. {0} reads them and fills in the form for you to check.'
                | t: (overview.hasValue() ? overview.value().analyst.name : 'AI')
            }}
          }
        </p>
      </div>
      <div class="actions">
        <cv-scan-button [prepare]="prepare()" />
        <button type="button" class="button" [disabled]="busy()" (click)="start()">
          {{ 'Start with a receipt' | t }}
        </button>
        <a class="button" routerLink="/bulk">{{ 'Register several at once' | t }}</a>
      </div>
      @if (error() ?? (overview.error() && describeError(overview.error())); as message) {
        <p class="notice error" role="alert">{{ message }}</p>
      }
      @if (overview.hasValue()) {
        <cv-mailbox-hint
          [mailbox]="overview.value().mailbox"
          [analyst]="overview.value().analyst"
        />
      }
      @if (overview.hasValue() && overview.value().drafts.length) {
        <div class="drafts">
          <h3>{{ 'Continue where you left off' | t }}</h3>
          <ul>
            @for (draft of overview.value().drafts; track draft.id) {
              <li>
                <a [routerLink]="['/register', draft.id]">{{
                  draft.subject ?? ('Draft from {0}' | t: (draft.createdAt | date: 'medium'))
                }}</a>,
                @if (draft.subject) {
                  {{ 'email from {0}' | t: (draft.createdAt | date: 'medium') }},
                }
                {{ draft.files === 1 ? ('1 file' | t) : ('{0} files' | t: draft.files) }}
              </li>
            }
          </ul>
        </div>
      }
    </section>
  `,
  styles: `
    section {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: 0.75rem 1.5rem;
    }
    section > div:first-child {
      flex: 1 1 18rem;
    }
    p {
      margin: 0.25rem 0 0;
    }
    li {
      overflow-wrap: anywhere;
    }
    .notice,
    cv-mailbox-hint,
    .drafts {
      flex-basis: 100%;
    }
    ul {
      margin: 0.35rem 0 0;
      padding: 0;
      list-style: none;
    }
    li {
      padding: 0.35rem 0;
    }
  `,
})
export class DraftStarter {
  private readonly api = inject(IngestionApi);
  private readonly router = inject(Router);

  /** Called with the new draft before its page opens. */
  readonly prepare = input<(draft: string) => Promise<unknown>>(() => Promise.resolve());

  protected readonly describeError = describeError;
  protected readonly overview = httpResource<DraftOverview>(() => '/api/ingestions');
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected async start(): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      const draft = await this.api.start();
      await this.prepare()(draft);
      await this.router.navigate(['/register', draft]);
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
    }
  }
}
