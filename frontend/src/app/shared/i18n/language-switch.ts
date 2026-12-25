import { Component } from '@angular/core';
import { Language, TranslatePipe, language, rememberLanguage, useLanguage } from './i18n';

/** Two small flags. The names stay in their own language, so that everybody finds theirs. */
@Component({
  selector: 'cv-language-switch',
  imports: [TranslatePipe],
  template: `
    <div role="group" [attr.aria-label]="'Language' | t">
      <button
        type="button"
        lang="en"
        title="English"
        aria-label="English"
        [attr.aria-pressed]="language() === 'en'"
        (click)="choose('en')"
      >
        <svg viewBox="0 0 19 13" aria-hidden="true">
          <path fill="#fff" d="M0 0h19v13H0z" />
          <path
            stroke="#b22234"
            d="M0 .5h19M0 2.5h19M0 4.5h19M0 6.5h19M0 8.5h19M0 10.5h19M0 12.5h19"
          />
          <path fill="#3c3b6e" d="M0 0h8.5v7H0z" />
          <path
            stroke="#fff"
            stroke-width=".8"
            stroke-dasharray=".8 1.1"
            d="M1 1.4h7M2 2.8h6M1 4.2h7M2 5.6h6"
          />
        </svg>
      </button>
      <button
        type="button"
        lang="es"
        title="Español"
        aria-label="Español"
        [attr.aria-pressed]="language() === 'es'"
        (click)="choose('es')"
      >
        <svg viewBox="0 0 19 13" aria-hidden="true">
          <path fill="#aa151b" d="M0 0h19v13H0z" />
          <path fill="#f1bf00" d="M0 3.25h19v6.5H0z" />
          <path fill="#aa151b" d="M4.5 5h2.6v2.2a1.3 1.3 0 0 1-2.6 0z" />
        </svg>
      </button>
    </div>
  `,
  styles: `
    div {
      display: flex;
    }
    button {
      display: grid;
      place-items: center;
      min-width: 2.5rem;
      min-height: 2.75rem;
      padding: 0;
      border: 0;
      background: none;
      opacity: 0.55;

      &:hover {
        opacity: 1;
      }

      &[aria-pressed='true'] {
        opacity: 1;

        svg {
          outline: 2px solid var(--bronze-bright);
          outline-offset: 2px;
        }
      }
    }
    svg {
      width: 1.4rem;
      border-radius: 2px;
    }
  `,
})
export class LanguageSwitch {
  protected readonly language = language;

  protected choose(next: Language): void {
    rememberLanguage(next);
    void useLanguage(next);
  }
}
