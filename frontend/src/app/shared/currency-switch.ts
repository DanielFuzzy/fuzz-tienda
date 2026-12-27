import { Component, input, output } from '@angular/core';
import { Flag } from './flag';
import { TranslatePipe } from './i18n/i18n';
import { currencyLabel } from './money';

/** Like the switch for the language. The code tells the two apart. */
@Component({
  selector: 'cv-currency-switch',
  imports: [Flag, TranslatePipe],
  template: `
    <div role="group" [attr.aria-label]="'Currency' | t">
      @for (each of choices; track each.code) {
        <button
          type="button"
          [title]="label(each.code)"
          [attr.aria-label]="label(each.code)"
          [attr.aria-pressed]="code() === each.code"
          (click)="chosen.emit(each.code)"
        >
          <cv-flag [of]="each.flag" />
          {{ each.code }}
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
  `,
})
export class CurrencySwitch {
  /** Neither is chosen when it is another currency. */
  readonly code = input.required<string | null>();
  readonly chosen = output<'MXN' | 'USD'>();

  protected readonly label = currencyLabel;
  protected readonly choices = [
    { code: 'MXN', flag: 'mx' },
    { code: 'USD', flag: 'us' },
  ] as const;
}
