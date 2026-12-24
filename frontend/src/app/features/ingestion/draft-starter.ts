import { DatePipe } from '@angular/common';
import { httpResource } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { DraftOverview, IngestionApi } from './ingestion.api';

/** Offers to begin with files, and to continue what was interrupted. */
@Component({
  selector: 'cv-draft-starter',
  imports: [DatePipe, RouterLink],
  template: `
    <section class="panel" aria-labelledby="starter-heading">
      <div>
        <h2 id="starter-heading">Start with photos or a receipt</h2>
        <p class="muted">
          Everything you add is saved together with the cymbal.
          @if (overview.hasValue() && overview.value().analyst.available) {
            {{ overview.value().analyst.name }} can suggest the details for you to check.
          }
        </p>
      </div>
      <button type="button" class="button" [disabled]="busy()" (click)="start()">Add files</button>
      @if (error() ?? (overview.error() && describeError(overview.error())); as message) {
        <p class="notice error" role="alert">{{ message }}</p>
      }
      @if (overview.hasValue() && overview.value().drafts.length) {
        <div class="drafts">
          <h3>Continue where you left off</h3>
          <ul>
            @for (draft of overview.value().drafts; track draft.id) {
              <li>
                <a [routerLink]="['/register', draft.id]"
                  >Draft from {{ draft.createdAt | date: 'medium' }}</a
                >, {{ draft.files === 1 ? '1 file' : draft.files + ' files' }}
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
    .notice,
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

  protected readonly describeError = describeError;
  protected readonly overview = httpResource<DraftOverview>(() => '/api/ingestions');
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected async start(): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await this.router.navigate(['/register', await this.api.start()]);
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
    }
  }
}
