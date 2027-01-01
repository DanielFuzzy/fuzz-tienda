import { Component, inject, input, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { AuthService } from '../../core/auth/auth.service';
import { BrandLogo } from '../../shared/brand-logo';
import { TranslatePipe, t } from '../../shared/i18n/i18n';
import { LanguageSwitch } from '../../shared/i18n/language-switch';
import { PrivacyNote } from '../privacy/privacy-note';
import { GoogleButton } from './google-button';
import { SignInReason } from './sign-in-reason';
import { landing } from './login-page';

/** Anybody can make a client account, with Google or with an email and a password. */
@Component({
  selector: 'cv-signup-page',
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
        <h2>{{ 'Create an account' | t }}</h2>
        <cv-sign-in-reason [reason]="para()" />
        <cv-google-button [signUp]="true" (signedIn)="arrived()" />
        @if (error(); as message) {
          <p class="notice error" role="alert">{{ message }}</p>
        }
        <div class="field">
          <label for="name">{{ 'Your name' | t }}</label>
          <input id="name" formControlName="name" autocomplete="name" maxlength="100" />
        </div>
        <div class="field">
          <label for="email">{{ 'Email' | t }}</label>
          <input id="email" type="email" formControlName="email" autocomplete="email" />
        </div>
        <div class="field">
          <label for="password">{{ 'Password' | t }}</label>
          <input
            id="password"
            type="password"
            formControlName="password"
            autocomplete="new-password"
            aria-describedby="password-hint"
          />
          <p id="password-hint" class="hint">{{ 'At least 10 characters.' | t }}</p>
        </div>
        <cv-privacy-note [open]="true" />
        <button class="button primary" [disabled]="busy()">{{ 'Create an account' | t }}</button>
      </form>
      <div class="links">
        <p>
          {{ 'Have an account already?' | t }}
          <a routerLink="/login" [queryParams]="{ returnTo: returnTo(), para: para() }">{{
            'Sign in' | t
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
export class SignupPage {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  readonly returnTo = input<string>();

  /** Query parameter: what the shop wanted to do, from the heart or the cart. */
  readonly para = input<string>();

  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly form = new FormGroup({
    name: new FormControl('', { nonNullable: true }),
    email: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.email],
    }),
    password: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.minLength(10)],
    }),
  });

  protected async submit(): Promise<void> {
    if (this.form.invalid) {
      this.error.set(t('Enter your email and a password of at least 10 characters.'));
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      await this.auth.signUp(this.form.getRawValue());
      await this.arrived();
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
    }
  }

  protected async arrived(): Promise<void> {
    await this.router.navigateByUrl(landing(this.auth.admin(), this.returnTo() ?? '/cuenta'));
  }
}
