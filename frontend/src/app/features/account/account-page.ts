import { Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { AuthService } from '../../core/auth/auth.service';
import { BrandLogo } from '../../shared/brand-logo';
import { TranslatePipe, t } from '../../shared/i18n/i18n';
import { LanguageSwitch } from '../../shared/i18n/language-switch';
import { AccountApi, Me } from './account.api';

/** For clients, and for admins too: name, email, the ways in, signing out, deleting. */
@Component({
  selector: 'cv-account-page',
  imports: [TranslatePipe, ReactiveFormsModule, RouterLink, BrandLogo, LanguageSwitch],
  template: `
    <main>
      <cv-language-switch />
      <h1>
        <a routerLink="/catalogo"><cv-brand-logo /></a>
      </h1>
      @if (error(); as message) {
        <p class="notice error" role="alert">{{ message }}</p>
      }
      @if (me(); as me) {
        <section class="card">
          <h2>{{ 'My account' | t }}</h2>
          @if (notice(); as message) {
            <p class="notice" role="status">{{ message }}</p>
          }
          <dl>
            <dt>{{ 'Email' | t }}</dt>
            <dd>
              {{ me.email ?? '—' }}
              @if (me.email && !me.emailVerified) {
                <span class="unconfirmed">{{ 'Not confirmed yet' | t }}</span>
              }
            </dd>
            <dt>{{ 'How you sign in' | t }}</dt>
            <dd>{{ ways(me) }}</dd>
          </dl>
          @if (me.email && !me.emailVerified) {
            <button type="button" class="button" [disabled]="busy()" (click)="resend()">
              {{ 'Send the confirmation link again' | t }}
            </button>
          }
          @if (!me.owner) {
            <form [formGroup]="form" (ngSubmit)="rename()">
              <div class="field">
                <label for="name">{{ 'Your name' | t }}</label>
                <input id="name" formControlName="name" autocomplete="name" maxlength="100" />
              </div>
              <button class="button" [disabled]="busy()">{{ 'Save the name' | t }}</button>
            </form>
            @if (me.password) {
              <form [formGroup]="passwordForm" (ngSubmit)="changePassword()">
                <div class="field">
                  <label for="current">{{ 'Current password' | t }}</label>
                  <input
                    id="current"
                    type="password"
                    formControlName="current"
                    autocomplete="current-password"
                  />
                </div>
                <div class="field">
                  <label for="new-password">{{ 'New password' | t }}</label>
                  <input
                    id="new-password"
                    type="password"
                    formControlName="password"
                    autocomplete="new-password"
                    aria-describedby="new-password-hint"
                  />
                  <p id="new-password-hint" class="hint">{{ 'At least 10 characters.' | t }}</p>
                </div>
                <button class="button" [disabled]="busy()">
                  {{ 'Change the password' | t }}
                </button>
              </form>
            } @else {
              <p class="hint">
                {{ 'To sign in with a password too, ask for a link to choose one.' | t }}
                <a routerLink="/cuenta/olvide-mi-contrasena">{{ 'Choose a password' | t }}</a>
              </p>
            }
          }
          @if (me.role === 'admin') {
            <a class="button primary" routerLink="/storage">{{ 'My application' | t }}</a>
          }
          <button type="button" class="button" (click)="signOut()">{{ 'Sign out' | t }}</button>
          @if (!me.owner) {
            @if (confirmingDelete()) {
              <p>{{ 'Your account and everything in it go for good.' | t }}</p>
              <button type="button" class="button danger" [disabled]="busy()" (click)="delete()">
                {{ 'Yes, delete my account' | t }}
              </button>
              <button type="button" class="button" (click)="confirmingDelete.set(false)">
                {{ 'Keep it' | t }}
              </button>
            } @else {
              <button type="button" class="text-button" (click)="confirmingDelete.set(true)">
                {{ 'Delete my account' | t }}
              </button>
            }
          }
        </section>
      }
      <div class="links">
        <p>
          <a routerLink="/catalogo/favoritos">{{ 'My favorites' | t }}</a>
          ·
          <a routerLink="/catalogo/carrito">{{ 'My cart' | t }}</a>
          ·
          <a routerLink="/catalogo/pedidos">{{ 'My orders' | t }}</a>
          ·
          <a routerLink="/catalogo/ofertas">{{ 'My offers' | t }}</a>
        </p>
        <p>
          <a routerLink="/catalogo">{{ 'Back to the collection' | t }}</a>
        </p>
      </div>
    </main>
  `,
  styleUrl: '../auth/auth-card.scss',
  styles: `
    h1 a {
      color: inherit;
    }
    dl {
      display: grid;
      gap: 0.25rem;
      margin: 0;
    }
    dt {
      font-size: 0.875rem;
      color: var(--muted);
    }
    dd {
      margin: 0 0 0.5rem;
      overflow-wrap: anywhere;
    }
    .unconfirmed {
      display: block;
      font-size: 0.875rem;
      color: var(--muted);
    }
    form {
      padding: 0;
    }
  `,
})
export class AccountPage {
  private readonly api = inject(AccountApi);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  protected readonly me = signal<Me | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly notice = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly confirmingDelete = signal(false);
  protected readonly name = new FormControl('', { nonNullable: true });
  protected readonly form = new FormGroup({ name: this.name });
  protected readonly passwordForm = new FormGroup({
    current: new FormControl('', { nonNullable: true, validators: Validators.required }),
    password: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.minLength(10)],
    }),
  });

  constructor() {
    void this.load();
  }

  protected ways(me: Me): string {
    const ways = [me.password ? t('Email and password') : null, me.google ? 'Google' : null];
    return ways.filter((way) => way !== null).join(', ');
  }

  protected async rename(): Promise<void> {
    await this.act(async () => {
      await this.api.rename(this.name.value);
      this.auth.forget();
      await this.load();
      this.notice.set(t('Saved.'));
    });
  }

  protected async changePassword(): Promise<void> {
    if (this.passwordForm.invalid) {
      this.error.set(t('Enter your current password and a new one of at least 10 characters.'));
      return;
    }
    const { current, password } = this.passwordForm.getRawValue();
    await this.act(async () => {
      await this.api.changePassword(current, password);
      this.passwordForm.reset();
      this.notice.set(t('Your password is changed. Other devices were signed out.'));
    });
  }

  protected async resend(): Promise<void> {
    await this.act(async () => {
      const sent = await this.api.sendConfirmation();
      this.notice.set(
        sent
          ? t('We sent you a link. Open it to confirm your email.')
          : t("Emails can't be sent right now. Try again later."),
      );
    });
  }

  protected async signOut(): Promise<void> {
    await this.act(async () => {
      await this.auth.signOut();
      await this.router.navigate(['/catalogo']);
    });
  }

  protected async delete(): Promise<void> {
    await this.act(async () => {
      await this.api.delete();
      this.auth.forget();
      await this.router.navigate(['/catalogo']);
    });
  }

  private async load(): Promise<void> {
    try {
      const me = await this.api.me();
      this.me.set(me);
      this.name.setValue(me.name);
    } catch (error) {
      this.error.set(describeError(error));
    }
  }

  private async act(work: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    this.notice.set(null);
    try {
      await work();
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
    }
  }
}
