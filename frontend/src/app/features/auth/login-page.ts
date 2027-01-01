import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, input, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { AuthService } from '../../core/auth/auth.service';
import { LanguageSwitch } from '../../shared/i18n/language-switch';
import { BrandLogo } from '../../shared/brand-logo';
import { TranslatePipe, t } from '../../shared/i18n/i18n';
import { PrivacyNote } from '../privacy/privacy-note';
import { GoogleButton } from './google-button';
import { SignInReason } from './sign-in-reason';

@Component({
  selector: 'cv-login-page',
  imports: [
    TranslatePipe,
    ReactiveFormsModule,
    RouterLink,
    BrandLogo,
    LanguageSwitch,
    GoogleButton,
    PrivacyNote,
    SignInReason,
  ],
  template: `
    <main>
      <cv-language-switch />
      <h1><cv-brand-logo /></h1>
      <form [formGroup]="form" (ngSubmit)="submit()">
        <cv-sign-in-reason [reason]="para()" />
        <cv-google-button (signedIn)="arrived()" />
        @if (error(); as message) {
          <p class="notice error" role="alert">{{ message }}</p>
        }
        <div class="field">
          <label for="username">{{ 'Email' | t }}</label>
          <!-- Not of type email, because the owner has a username. -->
          <input
            id="username"
            formControlName="username"
            autocomplete="username"
            inputmode="email"
            autocapitalize="none"
            spellcheck="false"
          />
        </div>
        <div class="field">
          <label for="password">{{ 'Password' | t }}</label>
          <input
            id="password"
            type="password"
            formControlName="password"
            autocomplete="current-password"
          />
          <p class="hint">
            <a routerLink="/cuenta/olvide-mi-contrasena">{{ 'Forgot your password?' | t }}</a>
          </p>
        </div>
        <button class="button primary" [disabled]="busy()">{{ 'Sign in' | t }}</button>
        <cv-privacy-note />
      </form>
      <div class="links">
        <p>
          {{ 'New here?' | t }}
          <a routerLink="/registro" [queryParams]="{ returnTo: returnTo(), para: para() }">{{
            'Create an account' | t
          }}</a>
        </p>
        <p>
          <a routerLink="/catalogo">{{ 'See the collection without signing in' | t }}</a>
        </p>
      </div>
    </main>
  `,
  styleUrl: './auth-card.scss',
})
export class LoginPage {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  /** Query parameter with the page that asked for the login. */
  readonly returnTo = input<string>();

  /** Query parameter: what the shop wanted to do, from the heart or the cart. */
  readonly para = input<string>();

  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly form = new FormGroup({
    username: new FormControl('', { nonNullable: true, validators: Validators.required }),
    password: new FormControl('', { nonNullable: true, validators: Validators.required }),
  });

  protected async submit(): Promise<void> {
    if (this.form.invalid) {
      this.error.set(t('Enter your email and password.'));
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      const { username, password } = this.form.getRawValue();
      await this.auth.signIn(username, password);
      await this.arrived();
    } catch (error) {
      const rejected = error instanceof HttpErrorResponse && error.status === 401;
      this.error.set(rejected ? t('Wrong email or password.') : describeError(error));
    } finally {
      this.busy.set(false);
    }
  }

  /** Admins go where they were or to their home page, clients back to the shop. */
  protected async arrived(): Promise<void> {
    await this.router.navigateByUrl(landing(this.auth.admin(), this.returnTo()));
  }
}

/** Never sends a client to the private area, where they would only be sent back. */
export function landing(admin: boolean, returnTo: string | undefined): string {
  if (returnTo?.startsWith('/') && !returnTo.startsWith('//')) {
    const forClients = /^\/(catalogo|cuenta)(\/|\?|$)/.test(returnTo);
    if (admin || forClients) {
      return returnTo;
    }
  }
  return admin ? '/storage' : '/catalogo';
}
