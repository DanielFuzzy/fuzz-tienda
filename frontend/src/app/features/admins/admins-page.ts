import { httpResource } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { describeError } from '../../core/api/problem';
import { Questions } from '../../shared/questions';
import { LocalDatePipe, TranslatePipe, t } from '../../shared/i18n/i18n';
import { Admins, AdminsApi } from './admins.api';

/**
 * Only the owner sees it. An email becomes an admin at once if its account has confirmed it,
 * otherwise once it is confirmed, so that nobody gets admin rights by registering somebody else's
 * address.
 */
@Component({
  selector: 'cv-admins-page',
  imports: [ReactiveFormsModule, TranslatePipe, LocalDatePipe],
  template: `
    <div class="page-head">
      <div>
        <h1>{{ 'Admins' | t }}</h1>
        <p class="muted">
          {{ 'Admins see and change everything in the application, as you do.' | t }}
        </p>
      </div>
    </div>

    @if (error(); as message) {
      <p class="notice error" role="alert">{{ message }}</p>
    }
    @if (notice(); as message) {
      <p class="notice" role="status">{{ message }}</p>
    }

    <form class="panel add" [formGroup]="form" (ngSubmit)="grant()">
      <div class="field">
        <label for="email">{{ 'Email of the new admin' | t }}</label>
        <input id="email" type="email" formControlName="email" autocomplete="off" />
        <p class="muted hint">
          {{ 'The email they registered with, or their Google email.' | t }}
        </p>
      </div>
      <button class="button primary" [disabled]="busy()">{{ 'Make admin' | t }}</button>
    </form>

    @if (list.error(); as problem) {
      <p class="notice error" role="alert">{{ describeError(problem) }}</p>
    } @else if (list.value(); as list) {
      <h2>{{ 'Admins' | t }}</h2>
      <ul class="people">
        @for (admin of list.admins; track admin.email) {
          <li>
            <div>
              <strong>{{ admin.name }}</strong>
              <span class="muted">{{ admin.email }}</span>
              @if (admin.owner) {
                <span class="tag">{{ 'Owner' | t }}</span>
              }
            </div>
            @if (!admin.owner && admin.email; as address) {
              <button
                type="button"
                class="button danger"
                [disabled]="busy()"
                (click)="revoke(address)"
              >
                {{ 'Remove' | t }}
              </button>
            }
          </li>
        }
      </ul>
      @if (list.waiting.length) {
        <h2>{{ 'Waiting for a confirmed email' | t }}</h2>
        <ul class="people">
          @for (grant of list.waiting; track grant.email) {
            <li>
              <div>
                <strong>{{ grant.email }}</strong>
                <span class="muted">{{ grant.grantedAt | date: 'mediumDate' }}</span>
              </div>
              <button
                type="button"
                class="button"
                [disabled]="busy()"
                (click)="revoke(grant.email)"
              >
                {{ 'Withdraw' | t }}
              </button>
            </li>
          }
        </ul>
      }
    } @else {
      <p class="muted" role="status">{{ 'Loading…' | t }}</p>
    }
  `,
  styles: `
    .add {
      display: flex;
      flex-wrap: wrap;
      align-items: end;
      gap: 1rem;
      margin-bottom: 2rem;
    }
    .add .field {
      flex: 1 1 18rem;
    }
    .hint {
      margin: 0.25rem 0 0;
      font-size: 0.875rem;
    }
    h2 {
      margin: 1.5rem 0 0.75rem;
      font-size: 1.15rem;
    }
    .people {
      display: grid;
      gap: 0.5rem;
      margin: 0;
      padding: 0;
      list-style: none;
    }
    .people li {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: 0.75rem;
      padding: 0.75rem 1rem;
      border-radius: var(--radius);
      background: var(--surface);
    }
    .people li > div {
      display: flex;
      flex-wrap: wrap;
      align-items: baseline;
      gap: 0.5rem;
      overflow-wrap: anywhere;
    }
    .tag {
      font-size: 0.8rem;
      padding: 0.1rem 0.5rem;
      border: 1px solid var(--line);
      border-radius: 999px;
    }
  `,
})
export class AdminsPage {
  private readonly api = inject(AdminsApi);
  private readonly questions = inject(Questions);

  protected readonly describeError = describeError;
  protected readonly list = httpResource<Admins>(() => '/api/admins');
  protected readonly email = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, Validators.email],
  });
  protected readonly form = new FormGroup({ email: this.email });
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly notice = signal<string | null>(null);

  protected async grant(): Promise<void> {
    if (this.email.invalid) {
      this.error.set(t('Enter an email address.'));
      return;
    }
    const email = this.email.value.trim().toLowerCase();
    await this.act(async () => {
      const state = await this.api.grant(email);
      this.notice.set(
        state === 'ADMIN'
          ? t('{0} is an admin now.', email)
          : t('{0} becomes an admin once they sign in with Google or confirm this email.', email),
      );
      this.email.reset();
    });
  }

  protected async revoke(email: string): Promise<void> {
    const sure = await this.questions.ask({
      title: t('Take the admin rights from {0}?', email),
      detail: t('You can give them back later.'),
      yes: t('Take them away'),
      no: t('Cancel'),
      danger: true,
    });
    if (!sure) {
      return;
    }
    await this.act(async () => {
      await this.api.revoke(email);
      this.notice.set(t('{0} is no admin any more.', email));
    });
  }

  private async act(work: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    this.notice.set(null);
    try {
      await work();
      this.list.reload();
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
    }
  }
}
