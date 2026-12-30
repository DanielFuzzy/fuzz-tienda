import { Component, input, output } from '@angular/core';
import { Flag } from './flag';
import { Language, TranslatePipe, language, rememberLanguage, useLanguage } from './i18n/i18n';

/**
 * One choice for both: pesos in Spanish or dollars in English. The names stay in their own language,
 * so that everybody finds theirs.
 */
@Component({
  selector: 'cv-currency-switch',
  imports: [Flag, TranslatePipe],
  template: `
    <div role="group" [attr.aria-label]="'Currency and language' | t">
      @for (each of choices; track each.code) {
        <button
          type="button"
          [lang]="each.language"
          [title]="each.name"
          [attr.aria-label]="each.name"
          [attr.aria-pressed]="code() === each.code && language() === each.language"
          (click)="choose(each)"
        >
          <cv-flag [of]="each.flag" />
          <span class="code">{{ each.code }}</span>
        </button>
      }
    </div>
  `,
  styles: `
    div {
      display: flex;
      border: 1px solid var(--line);
      border-radius: 99px;
    }
    button {
      display: flex;
      align-items: center;
      gap: 0.4rem;
      min-height: 2.75rem;
      padding: 0 0.75rem;
      border: 1px solid transparent;
      border-radius: 99px;
      background: none;
      color: var(--ink-muted);
      font-size: 0.875rem;
      font-weight: 600;

      &:hover {
        color: var(--ink);
      }

      &[aria-pressed='true'] {
        border-color: var(--bronze-bright);
        color: var(--bronze-bright);
      }

      &[aria-pressed='false'] cv-flag {
        opacity: 0.55;
      }
    }
    /* Where room is short, the flags alone. Each button still says its name. */
    @media (max-width: 30rem) {
      :host(.tight) button {
        justify-content: center;
        width: 2.5rem;
        padding: 0;
      }
      :host(.tight) .code {
        display: none;
      }
    }
  `,
})
export class CurrencySwitch {
  /** Neither is chosen while the currency and the language don't belong together. */
  readonly code = input.required<string | null>();
  readonly chosen = output<'MXN' | 'USD'>();

  protected readonly language = language;
  protected readonly choices = [
    { code: 'MXN', flag: 'mx', language: 'es', name: 'MXN · Español' },
    { code: 'USD', flag: 'us', language: 'en', name: 'USD · English' },
  ] as const;

  protected choose(each: { code: 'MXN' | 'USD'; language: Language }): void {
    rememberLanguage(each.language);
    void useLanguage(each.language);
    this.chosen.emit(each.code);
  }
}
