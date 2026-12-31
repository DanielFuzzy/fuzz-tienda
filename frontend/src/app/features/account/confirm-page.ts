import { Component, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { AuthService } from '../../core/auth/auth.service';
import { BrandLogo } from '../../shared/brand-logo';
import { TranslatePipe } from '../../shared/i18n/i18n';
import { AccountApi } from './account.api';

/** Where the link in the confirmation email leads. */
@Component({
  selector: 'cv-confirm-page',
  imports: [TranslatePipe, RouterLink, BrandLogo],
  template: `
    <main>
      <h1><cv-brand-logo /></h1>
      <section class="card">
        @switch (state()) {
          @case ('busy') {
            <p role="status">{{ 'Confirming your email…' | t }}</p>
          }
          @case ('done') {
            <p role="status">{{ 'Your email is confirmed. Thank you.' | t }}</p>
          }
          @case ('failed') {
            <p class="notice error" role="alert">{{ error() }}</p>
          }
        }
        <a class="button primary" routerLink="/cuenta">{{ 'My account' | t }}</a>
      </section>
    </main>
  `,
  styleUrl: '../auth/auth-card.scss',
})
export class ConfirmPage {
  private readonly api = inject(AccountApi);
  private readonly auth = inject(AuthService);

  /** Query parameter from the link. */
  readonly token = input<string>();

  protected readonly state = signal<'busy' | 'done' | 'failed'>('busy');
  protected readonly error = signal<string | null>(null);

  constructor() {
    queueMicrotask(() => void this.confirm());
  }

  private async confirm(): Promise<void> {
    try {
      // The session check delivers the CSRF cookie first.
      await this.auth.refresh();
      await this.api.confirm(this.token() ?? '');
      this.auth.forget();
      this.state.set('done');
    } catch (error) {
      this.error.set(describeError(error));
      this.state.set('failed');
    }
  }
}
