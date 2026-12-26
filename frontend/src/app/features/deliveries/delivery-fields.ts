import { Component, effect, input } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, ValidatorFn } from '@angular/forms';
import { TranslatePipe } from '../../shared/i18n/i18n';
import { DeliveryInput } from './deliveries.api';

const inOrder: ValidatorFn = (group) => {
  const { expectedFrom, expectedBy } = group.value;
  return expectedFrom && expectedBy && expectedFrom > expectedBy ? { reversed: true } : null;
};

/** What is known about a parcel. Whatever contains the fields does the saving. */
@Component({
  selector: 'cv-delivery-fields',
  imports: [ReactiveFormsModule, TranslatePipe],
  template: `
    <div class="fields" [formGroup]="form">
      <div class="field">
        <label for="delivery-from">{{ 'Expected from' | t }}</label>
        <input id="delivery-from" type="date" formControlName="expectedFrom" />
      </div>
      <div class="field">
        <label for="delivery-by">{{ 'Expected by' | t }}</label>
        <input id="delivery-by" type="date" formControlName="expectedBy" />
        @if (form.hasError('reversed')) {
          <small class="invalid">{{ 'The last day is before the first.' | t }}</small>
        }
      </div>
      <div class="field">
        <label for="delivery-carrier">{{ 'Carrier' | t }}</label>
        <input id="delivery-carrier" formControlName="carrier" maxlength="100" />
      </div>
      <div class="field">
        <label for="delivery-number">{{ 'Tracking number' | t }}</label>
        <input id="delivery-number" formControlName="trackingNumber" maxlength="100" />
      </div>
      <label class="check wide">
        <input type="checkbox" formControlName="shipped" />
        {{ 'The seller has sent it' | t }}
      </label>
    </div>
  `,
  styles: `
    .check {
      display: flex;
      gap: 0.5rem;
      align-items: center;
    }
  `,
})
export class DeliveryFields {
  /** Values to put into the fields. Everything else stays as it is. */
  readonly suggestion = input<Partial<DeliveryInput>>();

  protected readonly form = new FormGroup(
    {
      shipped: new FormControl(false, { nonNullable: true }),
      expectedFrom: new FormControl<string | null>(null),
      expectedBy: new FormControl<string | null>(null),
      carrier: new FormControl<string | null>(null),
      trackingNumber: new FormControl<string | null>(null),
    },
    inOrder,
  );

  constructor() {
    effect(() => {
      const suggestion = this.suggestion();
      if (suggestion) {
        this.form.patchValue(suggestion);
      }
    });
  }

  /** What the fields show right now, valid or not. */
  current(): DeliveryInput {
    const value = this.form.getRawValue();
    return {
      shipped: value.shipped,
      expectedFrom: value.expectedFrom || null,
      expectedBy: value.expectedBy || null,
      carrier: value.carrier?.trim() || null,
      trackingNumber: value.trackingNumber?.trim() || null,
    };
  }

  /** Null while something is wrong with it. */
  read(): DeliveryInput | null {
    return this.form.valid ? this.current() : null;
  }
}
