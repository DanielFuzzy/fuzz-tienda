import { Component, inject, input, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { AuthService } from '../../core/auth/auth.service';
import { BrandLogo } from '../../shared/brand-logo';
import { TranslatePipe, t } from '../../shared/i18n/i18n';
import { LanguageSwitch } from '../../shared/i18n/language-switch';
import { landing } from '../auth/login-page';
import { AccountApi } from './account.api';

/** Where the link in the email for a forgotten password leads. Signs in once it is set. */
@Component({
  selector: 'cv-reset-password-page',
  imports: [TranslatePipe, ReactiveFormsModule, RouterLink, BrandLogo, LanguageSwitch],
  template: `
    <main>
      <cv-language-switch />
      <h1>
        <a routerLink="/catalogo"><cv-brand-logo /></a>
      </h1>
      <form [formGroup]="form" (ngSubmit)="submit()">
        <h2>{{ 'Choose a new password' | t }}</h2>
        @if (error(); as message) {
          <p class="notice error" role="alert">{{ message }}</p>
        }
        <div class="field">
          <label for="password">{{ 'New password' | t }}</label>
          <input
            id="password"
            type="password"
            formControlName="password"
            autocomplete="new-password"
            aria-describedby="password-hint"
          />
          <p id="password-hint" class="hint">{{ 'At least 10 characters.' | t }}</p>
        </div>
        <div class="field">
          <label for="again">{{ 'The new password again' | t }}</label>
          <input id="again" type="password" formControlName="again" autocomplete="new-password" />
        </div>
        <button class="button primary" [disabled]="busy()">{{ 'Save the password' | t }}</button>
      </form>
      <div class="links">
        <p>
          <a routerLink="/cuenta/olvide-mi-contrasena">{{ 'Ask for a new link' | t }}</a>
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
export class ResetPasswordPage {
  private readonly api = inject(AccountApi);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  /** Query parameter from the link. */
  readonly token = input<string>();

  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly form = new FormGroup({
    password: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.minLength(10)],
    }),
    again: new FormControl('', { nonNullable: true }),
  });

  protected async submit(): Promise<void> {
    const { password, again } = this.form.getRawValue();
    if (this.form.invalid) {
      this.error.set(t('The password needs at least 10 characters.'));
      return;
    }
    if (password !== again) {
      this.error.set(t('The two passwords are not the same.'));
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      // The session check delivers the CSRF cookie first.
      await this.auth.refresh();
      await this.api.resetPassword(this.token() ?? '', password);
      await this.auth.refresh();
      await this.router.navigateByUrl(landing(this.auth.admin(), '/cuenta'));
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
    }
  }
}
