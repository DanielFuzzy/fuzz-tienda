import { Component, inject, signal } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { describeError } from '../api/problem';
import { AuthService } from '../auth/auth.service';

@Component({
  selector: 'cv-shell',
  imports: [RouterLink, RouterLinkActive, RouterOutlet],
  templateUrl: './shell.html',
  styleUrl: './shell.scss',
  host: { '(document:keydown.escape)': 'menuOpen.set(false)' },
})
export class Shell {
  private readonly router = inject(Router);
  protected readonly auth = inject(AuthService);
  protected readonly error = signal<string | null>(null);

  protected readonly links = [
    { path: '/', label: 'Dashboard', exact: true },
    { path: '/collection', label: 'Collection', exact: false },
    { path: '/storage', label: 'Storage', exact: false },
    { path: '/qr', label: 'QR labels', exact: false },
  ];
  /** On phones these wait behind a button. */
  protected readonly moreLinks = [
    { path: '/register', label: 'Register', exact: false },
    { path: '/acquisitions', label: 'Acquisitions', exact: false },
    { path: '/valuation', label: 'Valuation', exact: false },
    { path: '/catalog', label: 'Catalog', exact: false },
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
