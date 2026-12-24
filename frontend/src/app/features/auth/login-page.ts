import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, input, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { AuthService } from '../../core/auth/auth.service';
import { Disc } from '../../shared/disc';

@Component({
  selector: 'cv-login-page',
  imports: [ReactiveFormsModule, Disc],
  template: `
    <main>
      <cv-disc [inches]="24" />
      <h1>Cymbal Vault</h1>
      <form [formGroup]="form" (ngSubmit)="submit()">
        @if (error(); as message) {
          <p class="notice error" role="alert">{{ message }}</p>
        }
        <div class="field">
          <label for="username">Username</label>
          <input id="username" formControlName="username" autocomplete="username" />
        </div>
        <div class="field">
          <label for="password">Password</label>
          <input
            id="password"
            type="password"
            formControlName="password"
            autocomplete="current-password"
          />
        </div>
        <button class="button primary" [disabled]="busy()">Sign in</button>
      </form>
    </main>
  `,
  styles: `
    :host {
      display: grid;
      place-items: center;
      min-height: 100dvh;
      padding: 1.5rem;
      background: var(--vault);
    }
    main {
      width: min(100%, 22rem);
    }
    cv-disc {
      width: 6rem;
      margin-bottom: 1.25rem;
    }
    h1 {
      margin-bottom: 1.5rem;
      color: var(--on-vault);
    }
    form {
      display: grid;
      gap: 1.1rem;
      padding: 1.5rem;
      border-radius: var(--radius);
      background: var(--surface);
    }
    .notice {
      margin: 0;
    }
  `,
})
export class LoginPage {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  /** Query parameter with the page that asked for the login. */
  readonly returnTo = input<string>();

  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly form = new FormGroup({
    username: new FormControl('', { nonNullable: true, validators: Validators.required }),
    password: new FormControl('', { nonNullable: true, validators: Validators.required }),
  });

  protected async submit(): Promise<void> {
    if (this.form.invalid) {
      this.error.set('Enter your username and password.');
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      const { username, password } = this.form.getRawValue();
      await this.auth.signIn(username, password);
      await this.router.navigateByUrl(this.returnTo() ?? '/');
    } catch (error) {
      const rejected = error instanceof HttpErrorResponse && error.status === 401;
      this.error.set(rejected ? 'Wrong username or password.' : describeError(error));
    } finally {
      this.busy.set(false);
    }
  }
}
