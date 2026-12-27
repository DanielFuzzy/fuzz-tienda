import { Component, inject, signal } from '@angular/core';
import { RouterLink, RouterOutlet } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { BrandLogo } from '../../shared/brand-logo';
import { LanguageSwitch } from '../../shared/i18n/language-switch';
import { TranslatePipe } from '../../shared/i18n/i18n';

/** What surrounds the public pages. Everybody can open them without an account. */
@Component({
  selector: 'cv-showroom-frame',
  imports: [BrandLogo, LanguageSwitch, RouterLink, RouterOutlet, TranslatePipe],
  template: `
    <a class="skip" href="#main">{{ 'Skip to content' | t }}</a>
    <header>
      <a class="brand" routerLink="/explore">
        <cv-brand-logo compact />
      </a>
      <cv-language-switch />
      @if (owner()) {
        <a routerLink="/">{{ 'My application' | t }}</a>
      } @else {
        <a routerLink="/login">{{ 'Sign in' | t }}</a>
      }
    </header>
    <main id="main" tabindex="-1"><router-outlet /></main>
  `,
  styles: `
    header {
      display: flex;
      align-items: center;
      gap: 1rem;
      min-height: 4.25rem;
      padding: 0 clamp(1rem, 4vw, 3rem);
      border-bottom: 1px solid var(--line);
      background: var(--vault);
    }
    .brand {
      display: flex;
      margin-right: auto;
    }
    main {
      max-width: 92rem;
      margin: 0 auto;
      padding: clamp(1.25rem, 4vw, 2.5rem) clamp(1rem, 4vw, 3rem) 4rem;
      outline: none;
    }
    .skip {
      position: absolute;
      left: -100vw;
    }
    .skip:focus {
      left: 1rem;
      top: 1rem;
      z-index: 2;
      padding: 0.5rem 1rem;
      background: var(--surface);
    }
  `,
})
export class ShowroomFrame {
  protected readonly owner = signal(false);

  constructor() {
    // Only decides which link is offered. Without an answer, it is the one for visitors.
    inject(AuthService)
      .isSignedIn()
      .then((signedIn) => this.owner.set(signedIn))
      .catch(() => undefined);
  }
}
