import { Component, DestroyRef, effect, inject, signal } from '@angular/core';
import { Router, RouterLink, RouterOutlet } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { BrandLogo } from '../../shared/brand-logo';
import { TranslatePipe } from '../../shared/i18n/i18n';
import { CurrencySwitch } from '../../shared/currency-switch';
import { ShopCurrency } from './shop-currency';
import { ShopSounds } from './shop-sounds';
import { ShowroomVisit } from './wishes';

/** What surrounds the public pages. Everybody can open them without an account. */
@Component({
  selector: 'cv-showroom-frame',
  imports: [BrandLogo, CurrencySwitch, RouterLink, RouterOutlet, TranslatePipe],
  template: `
    <a class="skip" href="#main">{{ 'Skip to content' | t }}</a>
    <header>
      <a class="brand" routerLink="/catalogo">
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
        <cv-currency-switch class="tight" [code]="currency.code()" />
      </div>
      @switch (visitor()) {
        @case ('admin') {
          <a class="account" routerLink="/storage" [attr.aria-label]="'My application' | t">
            <span class="long">{{ 'My application' | t }}</span>
            <span class="short" aria-hidden="true">{{ 'My app' | t }}</span>
          </a>
        }
        @case ('client') {
          <a class="account name" routerLink="/cuenta" [attr.aria-label]="'My account' | t">{{
            auth.name()
          }}</a>
          <button type="button" class="text-button sign-out" (click)="signOut()">
            {{ 'Sign out' | t }}
          </button>
        }
        @default {
          <a class="account" routerLink="/login" [queryParams]="{ returnTo: router.url }">{{
            'Sign in' | t
          }}</a>
        }
      }
    </header>
    <main id="main" tabindex="-1"><router-outlet /></main>
  `,
  styles: `
    /* Always one line of the same height. Where room is short, things get smaller instead. */
    header {
      display: flex;
      flex-wrap: nowrap;
      align-items: center;
      gap: clamp(0.5rem, 2.5vw, 1rem);
      height: 4.25rem;
      padding: 0 clamp(0.75rem, 4vw, 3rem);
      border-bottom: 1px solid var(--line);
      background: var(--vault);
      white-space: nowrap;
    }
    .brand {
      flex: none;
      display: flex;
      margin-right: auto;
    }
    .controls {
      flex: none;
      display: flex;
      align-items: center;
      gap: clamp(0.25rem, 1.5vw, 0.75rem);
    }
    /* Only if a very long translation would not fit. */
    .account {
      min-width: 0;
      overflow: hidden;
      text-overflow: ellipsis;
    }
    .name {
      max-width: 10rem;
    }
    .sign-out {
      flex: none;
    }
    .short {
      display: none;
    }
    @media (max-width: 30rem) {
      .long {
        display: none;
      }
      .short {
        display: inline;
      }
      header .sound {
        width: 2.5rem;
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
  protected readonly auth = inject(AuthService);
  protected readonly router = inject(Router);
  /** Only decides which links are offered. Without an answer, they are the ones for visitors. */
  protected readonly visitor = signal<'visitor' | 'client' | 'admin'>('visitor');
  protected readonly sounds = inject(ShopSounds);

  constructor() {
    const visit = inject(ShowroomVisit);
    this.sounds.visit(inject(DestroyRef));
    effect(() => this.sounds.play(visit.opened()));
    this.auth
      .current()
      .then((session) =>
        this.visitor.set(
          !session.authenticated ? 'visitor' : session.role === 'admin' ? 'admin' : 'client',
        ),
      )
      .catch(() => undefined);
  }

  protected async signOut(): Promise<void> {
    try {
      await this.auth.signOut();
    } finally {
      this.visitor.set('visitor');
    }
  }
}
