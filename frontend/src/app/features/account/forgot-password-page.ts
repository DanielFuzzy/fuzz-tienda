import { Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { AuthService } from '../../core/auth/auth.service';
import { BrandLogo } from '../../shared/brand-logo';
import { TranslatePipe, t } from '../../shared/i18n/i18n';
import { LanguageSwitch } from '../../shared/i18n/language-switch';
import { AccountApi } from './account.api';

/**
 * Asks for a link that sets a new password. It says the same whether an account has the email or
 * not, so that nobody learns who has one.
 */
@Component({
  selector: 'cv-forgot-password-page',
  imports: [TranslatePipe, ReactiveFormsModule, RouterLink, BrandLogo, LanguageSwitch],
  template: `
    <main>
      <cv-language-switch />
      <h1>
        <a routerLink="/catalogo"><cv-brand-logo /></a>
      </h1>
      <form [formGroup]="form" (ngSubmit)="submit()">
        <h2>{{ 'Forgot your password?' | t }}</h2>
        @if (sent(); as outcome) {
          @if (outcome === 'sent') {
            <p class="notice" role="status">
              {{
                'If an account has this email, a link to choose a new password is on its way. It works for one hour.'
                  | t
              }}
            </p>
            <p class="hint">{{ 'Look in your spam folder too.' | t }}</p>
          } @else {
            <p class="notice error" role="alert">
              {{ "Emails can't be sent right now. Try again later." | t }}
            </p>
          }
        } @else {
          <p>{{ 'We send you a link to choose a new password.' | t }}</p>
          @if (error(); as message) {
            <p class="notice error" role="alert">{{ message }}</p>
          }
          <div class="field">
            <label for="email">{{ 'Email' | t }}</label>
            <input id="email" type="email" formControlName="email" autocomplete="email" />
          </div>
          <button class="button primary" [disabled]="busy()">{{ 'Send the link' | t }}</button>
        }
      </form>
      <div class="links">
        <p>
          <a routerLink="/login">{{ 'Back to signing in' | t }}</a>
        </p>
      </div>
    </main>
  `,
  styleUrl: '../auth/auth-card.scss',
  styles: `
    h1 a {
      color: inherit;
    }
  `,
})
export class ForgotPasswordPage {
  private readonly api = inject(AccountApi);
  private readonly auth = inject(AuthService);

  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly sent = signal<'sent' | 'off' | null>(null);
  protected readonly email = new FormControl('', {
    nonNullable: true,
    validators: [Validators.required, Validators.email],
  });
  protected readonly form = new FormGroup({ email: this.email });

  protected async submit(): Promise<void> {
    if (this.email.invalid) {
      this.error.set(t('Enter your email.'));
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      // The session check delivers the CSRF cookie first.
      await this.auth.refresh();
      const on = await this.api.forgotPassword(this.email.value.trim());
      this.sent.set(on ? 'sent' : 'off');
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
    }
  }
}
