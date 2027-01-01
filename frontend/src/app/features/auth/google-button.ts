import {
  Component,
  ElementRef,
  effect,
  inject,
  input,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { AuthService } from '../../core/auth/auth.service';
import { describeError } from '../../core/api/problem';
import { TranslatePipe, language, t } from '../../shared/i18n/i18n';
import { GoogleAccountsId, loadGoogle } from './google-identity';

/**
 * Google's own button, only when signing in with Google is set up. It hands over an ID token,
 * which the server checks.
 */
@Component({
  selector: 'cv-google-button',
  imports: [TranslatePipe],
  template: `
    @if (shown()) {
      <div class="google" #button></div>
      @if (error(); as message) {
        <p class="notice error" role="alert">{{ message }}</p>
      }
      <p class="or">{{ 'or' | t }}</p>
    }
  `,
  styles: `
    :host {
      display: grid;
      gap: 0.75rem;
    }
    .google {
      display: flex;
      justify-content: center;
      min-height: 44px;
      /* Google's frame is light. In a dark page browsers would put a white box behind it. */
      color-scheme: light;
    }
    .or {
      display: flex;
      align-items: center;
      gap: 0.75rem;
      margin: 0;
      color: var(--ink-muted);

      &::before,
      &::after {
        content: '';
        flex: 1;
        border-top: 1px solid var(--line);
      }
    }
    .notice {
      margin: 0;
    }
  `,
})
export class GoogleButton {
  private readonly auth = inject(AuthService);

  /** On the sign-up page, Google says "Sign up with". */
  readonly signUp = input(false);
  readonly signedIn = output<void>();

  protected readonly shown = signal(false);
  protected readonly error = signal<string | null>(null);
  private readonly button = viewChild<ElementRef<HTMLElement>>('button');

  private readonly google = signal<GoogleAccountsId | null>(null);

  constructor() {
    void this.start();
    // Drawn once both Google's script and the place for the button are there.
    effect(() => {
      const google = this.google();
      const element = this.button()?.nativeElement;
      if (google && element && !element.childElementCount) {
        google.renderButton(element, {
          theme: 'outline',
          size: 'large',
          shape: 'rectangular',
          logo_alignment: 'center',
          text: this.signUp() ? 'signup_with' : 'continue_with',
          // As wide as the form, within what Google allows.
          width: Math.round(Math.min(400, Math.max(200, element.clientWidth))),
          locale: language(),
        });
      }
    });
  }

  private async start(): Promise<void> {
    const ways = await this.auth.ways();
    const clientId = ways.google ? ways.googleClientId : null;
    if (!clientId) {
      return;
    }
    this.shown.set(true);
    try {
      const google = await loadGoogle();
      google.initialize({
        client_id: clientId,
        ux_mode: 'popup',
        context: this.signUp() ? 'signup' : 'signin',
        callback: (response) => void this.answered(response.credential),
      });
      this.google.set(google);
    } catch {
      this.error.set(t("Google can't be reached right now. Use your email instead."));
    }
  }

  private async answered(credential: string | undefined): Promise<void> {
    if (!credential) {
      return;
    }
    this.error.set(null);
    try {
      await this.auth.signInWithGoogle(credential);
      this.signedIn.emit();
    } catch (error) {
      this.error.set(describeError(error));
    }
  }
}
