import { Component, DestroyRef, effect, inject, signal } from '@angular/core';
import { RouterLink, RouterOutlet } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { BrandLogo } from '../../shared/brand-logo';
import { LanguageSwitch } from '../../shared/i18n/language-switch';
import { TranslatePipe } from '../../shared/i18n/i18n';
import { CurrencySwitch } from '../../shared/currency-switch';
import { ShopCurrency } from './shop-currency';
import { ShopSounds } from './shop-sounds';
import { ShowroomVisit } from './wishes';

/** What surrounds the public pages. Everybody can open them without an account. */
@Component({
  selector: 'cv-showroom-frame',
  imports: [BrandLogo, CurrencySwitch, LanguageSwitch, RouterLink, RouterOutlet, TranslatePipe],
  template: `
    <a class="skip" href="#main">{{ 'Skip to content' | t }}</a>
    <header>
      <a class="brand" routerLink="/explore">
        <cv-brand-logo compact />
      </a>
      <div class="controls">
        <button
          type="button"
          class="sound"
          [title]="'Music and sounds' | t"
          [attr.aria-label]="'Music and sounds' | t"
          [attr.aria-pressed]="sounds.on()"
          (click)="sounds.turn(!sounds.on())"
        >
          <svg viewBox="0 0 24 24" aria-hidden="true">
            <path class="speaker" d="M4 9.5h3.5L12 5.5v13l-4.5-4H4z" />
            @if (sounds.on()) {
              <path d="M15.5 9a4.5 4.5 0 0 1 0 6M18 6.5a8 8 0 0 1 0 11" />
            } @else {
              <path d="M16 9.5l5 5M21 9.5l-5 5" />
            }
          </svg>
        </button>
        <cv-currency-switch [code]="currency.code()" (chosen)="currency.choose($event)" />
        <cv-language-switch />
      </div>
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
    .controls {
      display: flex;
      align-items: center;
      gap: 0.75rem;
    }
    @media (max-width: 40rem) {
      header {
        flex-wrap: wrap;
        gap: 0 1rem;
        padding-top: 0.7rem;
      }
      .controls {
        order: 1;
        justify-content: space-between;
        width: 100%;
        padding: 0.35rem 0;
      }
      .sound {
        margin-left: -0.6rem;
      }
    }
    .sound {
      display: grid;
      place-items: center;
      width: 2.75rem;
      min-height: 2.75rem;
      padding: 0;
      border: 0;
      background: none;
      color: var(--ink-muted);

      &:hover,
      &[aria-pressed='true'] {
        color: var(--bronze-bright);
      }
    }
    svg {
      width: 1.5rem;
      fill: none;
      stroke: currentColor;
      stroke-width: 1.8;
      stroke-linecap: round;
      stroke-linejoin: round;
    }
    .speaker {
      fill: currentColor;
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
  protected readonly currency = inject(ShopCurrency);
  protected readonly owner = signal(false);
  protected readonly sounds = inject(ShopSounds);

  constructor() {
    const visit = inject(ShowroomVisit);
    this.sounds.visit(inject(DestroyRef));
    effect(() => this.sounds.play(visit.opened()));
    // Only decides which link is offered. Without an answer, it is the one for visitors.
    inject(AuthService)
      .isSignedIn()
      .then((signedIn) => this.owner.set(signedIn))
      .catch(() => undefined);
  }
}
