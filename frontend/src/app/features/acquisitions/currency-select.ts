import { Component, computed, input, model } from '@angular/core';
import { currencyLabel } from '../../shared/money';

const COMMON = ['EUR', 'USD', 'GBP', 'JPY', 'CHF', 'CAD', 'AUD', 'MXN', 'ARS'];

@Component({
  selector: 'cv-currency-select',
  template: `
    <select [id]="controlId()" #field (change)="value.set(field.value)">
      <option value="" [selected]="!value()">Choose a currency</option>
      <optgroup label="Common">
        @for (code of common; track code) {
          <option [value]="code" [selected]="code === value()">{{ label(code) }}</option>
        }
      </optgroup>
      <optgroup label="All others">
        @for (code of others(); track code) {
          <option [value]="code" [selected]="code === value()">{{ label(code) }}</option>
        }
      </optgroup>
    </select>
  `,
  styles: `
    :host {
      display: contents;
    }
    select {
      width: 100%;
      min-height: 2.75rem;
      padding: 0.5rem 0.7rem;
      border: 1px solid var(--field-line);
      border-radius: var(--radius);
      background: var(--surface);
    }
  `,
})
export class CurrencySelect {
  readonly controlId = input.required<string>();
  readonly known = input.required<string[]>();
  /** Empty while nothing is chosen. */
  readonly value = model.required<string>();

  protected readonly common = COMMON;
  protected readonly label = currencyLabel;
  protected readonly others = computed(() => this.known().filter((code) => !COMMON.includes(code)));
}
