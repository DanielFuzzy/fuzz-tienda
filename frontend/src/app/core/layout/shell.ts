import { Component, inject, signal } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { describeError } from '../api/problem';
import { AuthService } from '../auth/auth.service';
import { LanguageSwitch } from '../../shared/i18n/language-switch';
import { TranslatePipe, text } from '../../shared/i18n/i18n';

@Component({
  selector: 'cv-shell',
  imports: [TranslatePipe, LanguageSwitch, RouterLink, RouterLinkActive, RouterOutlet],
  templateUrl: './shell.html',
  styleUrl: './shell.scss',
  host: { '(document:keydown.escape)': 'menuOpen.set(false)' },
})
export class Shell {
  private readonly router = inject(Router);
  protected readonly auth = inject(AuthService);
  protected readonly error = signal<string | null>(null);

  protected readonly links = [
    { path: '/', label: text('Dashboard'), exact: true },
    { path: '/collection', label: text('Collection'), exact: false },
    { path: '/storage', label: text('Storage'), exact: false },
    { path: '/qr', label: text('QR labels'), exact: false },
  ];
  /** On phones these wait behind a button. */
  protected readonly moreLinks = [
    { path: '/register', label: text('Register'), exact: false },
    { path: '/acquisitions', label: text('Acquisitions'), exact: false },
    { path: '/valuation', label: text('Valuation'), exact: false },
    { path: '/sales', label: text('Sales'), exact: false },
    { path: '/catalog', label: text('Catalog'), exact: false },
  ];
  protected readonly menuOpen = signal(false);

  protected async signOut(): Promise<void> {
    try {
      await this.auth.signOut();
      await this.router.navigate(['/login']);
    } catch (error) {
      this.error.set(describeError(error));
    }
  }
}
