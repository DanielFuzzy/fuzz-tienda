import { Component } from '@angular/core';
import { Flag } from '../flag';
import { Language, TranslatePipe, language, rememberLanguage, useLanguage } from './i18n';

/** Two small flags. The names stay in their own language, so that everybody finds theirs. */
@Component({
  selector: 'cv-language-switch',
  imports: [Flag, TranslatePipe],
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
        <cv-flag of="us" />
      </button>
      <button
        type="button"
        lang="es"
        title="Español"
        aria-label="Español"
        [attr.aria-pressed]="language() === 'es'"
        (click)="choose('es')"
      >
        <cv-flag of="mx" />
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

        cv-flag {
          border-radius: 2px;
          outline: 2px solid var(--bronze-bright);
          outline-offset: 2px;
        }
      }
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
