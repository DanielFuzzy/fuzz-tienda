import { DatePipe } from '@angular/common';
import { Component, computed, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { BrandLogo } from '../../shared/brand-logo';
import { TranslatePipe, language, t } from '../../shared/i18n/i18n';
import { LanguageSwitch } from '../../shared/i18n/language-switch';
import { UPDATED, noticeText } from './notice-text';
import { Privacy } from './privacy';

/**
 * The privacy notice, for everybody. Visitors never see one without the responsible. Admins do, as
 * a draft, so that it can be reviewed before it is published.
 */
@Component({
  selector: 'cv-privacy-page',
  imports: [BrandLogo, DatePipe, LanguageSwitch, RouterLink, TranslatePipe],
  template: `
    <header>
      <a class="brand" routerLink="/catalogo"><cv-brand-logo compact /></a>
      <cv-language-switch />
    </header>
    <main>
      <h1>{{ 'Privacy notice' | t }}</h1>
      @if (sections(); as all) {
        @if (draft()) {
          <p class="notice" role="status">
            {{
              'Draft that only admins see. It is published once the name, address and email of who is responsible are set.'
                | t
            }}
          </p>
        }
        <p class="date">
          {{ 'Last updated' | t }}:
          <time [attr.datetime]="updated">{{
            updated | date: 'longDate' : undefined : locale()
          }}</time>
        </p>
        @for (section of all; track section.title) {
          <section>
            <h2>{{ section.title }}</h2>
            @for (paragraph of section.paragraphs; track $index) {
              <p>{{ paragraph }}</p>
            }
            @if (section.points) {
              <ul>
                @for (point of section.points; track $index) {
                  <li>{{ point }}</li>
                }
              </ul>
            }
            @for (paragraph of section.after; track $index) {
              <p>{{ paragraph }}</p>
            }
          </section>
        }
      } @else if (!privacy.loading()) {
        <p>{{ 'The privacy notice is not published yet.' | t }}</p>
      }
      <p>
        <a routerLink="/catalogo">{{ 'Back to the collection' | t }}</a>
      </p>
    </main>
  `,
  styles: `
    :host {
      display: block;
      min-height: 100dvh;
      background: var(--vault);
    }
    header {
      display: flex;
      align-items: center;
      justify-content: space-between;
      height: 4.25rem;
      padding: 0 clamp(0.75rem, 4vw, 3rem);
      border-bottom: 1px solid var(--line);
    }
    .brand {
      display: flex;
    }
    main {
      max-width: 44rem;
      margin: 0 auto;
      padding: clamp(1.5rem, 5vw, 3rem) 1.25rem 4rem;
      line-height: 1.6;
      overflow-wrap: break-word;
    }
    h1 {
      margin: 0 0 0.5rem;
    }
    h2 {
      margin: 2rem 0 0.5rem;
      font-size: 1.25rem;
      line-height: 1.3;
    }
    p {
      margin: 0.5rem 0;
    }
    ul {
      margin: 0.5rem 0;
      padding-left: 1.25rem;
    }
    li + li {
      margin-top: 0.35rem;
    }
    .date {
      color: var(--ink-muted);
    }
    main > p:last-child {
      margin-top: 2.5rem;
    }
  `,
})
export class PrivacyPage {
  protected readonly privacy = inject(Privacy);
  private readonly auth = inject(AuthService);

  protected readonly updated = UPDATED;
  protected readonly locale = computed(() => (language() === 'es' ? 'es-MX' : 'en-US'));
  protected readonly draft = computed(
    () => !this.privacy.loading() && !this.privacy.responsible() && this.auth.admin(),
  );

  constructor() {
    // The page is open to everybody, so nobody has asked yet who is looking.
    void this.auth.current().catch(() => undefined);
  }

  protected readonly sections = computed(() => {
    const who = this.privacy.responsible();
    if (who) {
      return noticeText(language(), who);
    }
    return this.draft()
      ? noticeText(language(), {
          name: `[${t('name missing')}]`,
          address: `[${t('address missing')}]`,
          email: `[${t('email missing')}]`,
        })
      : null;
  });
}
