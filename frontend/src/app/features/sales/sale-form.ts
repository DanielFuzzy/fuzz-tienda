import { httpResource } from '@angular/common/http';
import { Typed } from '../../shared/unsaved';
import { Component, OnInit, input, linkedSignal, output, signal } from '@angular/core';
import {
  AbstractControl,
  FormControl,
  FormGroup,
  ReactiveFormsModule,
  Validators,
} from '@angular/forms';
import { TranslatePipe } from '../../shared/i18n/i18n';
import { Currencies } from '../acquisitions/acquisitions.api';
import { CurrencySelect } from '../acquisitions/currency-select';
import { Sale, SaleInput } from './sales.api';

const today = () => new Date().toLocaleDateString('sv');
const cost = () => new FormControl<number | null>(null, Validators.min(0));

/** What a cymbal was really sold for. Whoever shows the form does the saving. */
@Component({
  selector: 'cv-sale-form',
  imports: [Typed, CurrencySelect, ReactiveFormsModule, TranslatePipe],
  template: `
    <form cvTyped [formGroup]="form" (ngSubmit)="submit()">
      <div class="fields">
        <div class="field">
          <label for="sale-price">{{ 'What the buyer paid' | t }}</label>
          <input
            id="sale-price"
            type="number"
            inputmode="decimal"
            step="any"
            formControlName="price"
          />
          @if (invalid(form.controls.price)) {
            <small class="invalid">{{ 'Enter more than 0.' | t }}</small>
          }
        </div>
        <div class="field">
          <label for="sale-currency">{{ 'Currency' | t }}</label>
          <cv-currency-select
            controlId="sale-currency"
            [known]="currencies.hasValue() ? currencies.value().known : []"
            [(value)]="currency"
          />
          @if (tried() && !currency()) {
            <small class="invalid">{{ 'Choose a currency.' | t }}</small>
          }
        </div>
        <div class="field">
          <label for="sale-date">{{ 'Day of the sale' | t }}</label>
          <input id="sale-date" type="date" formControlName="soldOn" [max]="today" />
          @if (invalid(form.controls.soldOn) || late()) {
            <small class="invalid">{{ 'Enter a date that is not in the future.' | t }}</small>
          }
        </div>
        <div class="field">
          <label for="sale-fees">{{ 'Fees of the marketplace and the payment' | t }}</label>
          <input id="sale-fees" type="number" min="0" step="any" formControlName="fees" />
        </div>
        <div class="field">
          <label for="sale-shipping">{{ 'Shipping that you paid' | t }}</label>
          <input id="sale-shipping" type="number" min="0" step="any" formControlName="shipping" />
        </div>
        <div class="field">
          <label for="sale-other">{{ 'Other costs of the sale' | t }}</label>
          <input id="sale-other" type="number" min="0" step="any" formControlName="otherCosts" />
        </div>
        <div class="field wide">
          <label for="sale-note">{{ 'Note' | t }}</label>
          <input id="sale-note" maxlength="1000" formControlName="note" />
        </div>
      </div>
      <p class="muted">
        {{ 'Leave a cost empty if you don’t know it. Enter 0 if there was none.' | t }}
      </p>
      <div class="actions">
        <button class="button primary" [disabled]="busy()">{{ 'Save sale' | t }}</button>
        <button type="button" class="button" (click)="cancelled.emit()">{{ 'Cancel' | t }}</button>
      </div>
    </form>
  `,
  styles: `
    .invalid {
      color: var(--danger);
    }
  `,
})
export class SaleForm implements OnInit {
  /** The one to correct, or null for a new one. */
  readonly sale = input<Sale | null>(null);
  readonly busy = input(false);
  readonly saved = output<SaleInput>();
  readonly cancelled = output<void>();

  protected readonly today = today();
  protected readonly tried = signal(false);
  protected readonly currencies = httpResource<Currencies>(() => '/api/currencies');
  protected readonly currency = linkedSignal<string, string>({
    source: () =>
      this.sale()?.details.price.currency ??
      (this.currencies.hasValue() ? this.currencies.value().reporting : null) ??
      '',
    computation: (preset, previous) => previous?.value || preset,
  });
  protected readonly form = new FormGroup({
    price: new FormControl<number | null>(null, [Validators.required, Validators.min(0.01)]),
    soldOn: new FormControl(today(), { nonNullable: true, validators: Validators.required }),
    fees: cost(),
    shipping: cost(),
    otherCosts: cost(),
    note: new FormControl<string | null>(null),
  });

  ngOnInit(): void {
    const earlier = this.sale()?.details;
    if (earlier) {
      this.form.setValue({
        price: earlier.price.amount,
        soldOn: earlier.soldOn,
        fees: earlier.costs.fees,
        shipping: earlier.costs.shipping,
        otherCosts: earlier.costs.other,
        note: earlier.note,
      });
    }
  }

  protected late(): boolean {
    return this.form.controls.soldOn.value > this.today;
  }

  protected invalid(control: AbstractControl): boolean {
    return control.touched && control.invalid;
  }

  protected submit(): void {
    this.form.markAllAsTouched();
    this.tried.set(true);
    if (this.form.invalid || this.late() || !this.currency()) {
      return;
    }
    const { price, note, ...rest } = this.form.getRawValue();
    this.saved.emit({
      ...rest,
      price: price!,
      currency: this.currency(),
      note: note?.trim() || null,
    });
  }
}
