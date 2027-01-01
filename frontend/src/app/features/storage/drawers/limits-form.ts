import { Typed } from '../../../shared/unsaved';
import { Component, OnInit, input, output } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { TranslatePipe } from '../../../shared/i18n/i18n';
import { ColumnLimits, DrawerSettings } from './drawers.api';

const kilogramsControl = (...validators: (typeof Validators.required)[]) =>
  new FormControl<number | null>(null, [
    Validators.min(0.001),
    Validators.max(1000),
    ...validators,
  ]);
const inGrams = (kilograms: number) => Math.round(kilograms * 1000);

/** How much a drawer holds, and whether the owner has verified it. */
@Component({
  selector: 'cv-drawer-form',
  imports: [Typed, TranslatePipe, ReactiveFormsModule],
  template: `
    <form cvTyped [formGroup]="form" (ngSubmit)="submit()">
      <div class="fields">
        <div class="field">
          <label for="drawer-limit">{{ 'Weight limit (kg)' | t }}</label>
          <input
            id="drawer-limit"
            type="number"
            inputmode="decimal"
            step="any"
            formControlName="limit"
          />
          @if (form.controls.limit.touched && form.controls.limit.invalid) {
            <small class="invalid">{{ 'Enter up to 1000 kg.' | t }}</small>
          }
        </div>
        <div class="field wide">
          <label for="drawer-notes">{{ 'Notes (optional)' | t }}</label>
          <textarea id="drawer-notes" formControlName="notes" maxlength="2000"></textarea>
        </div>
      </div>
      <label class="check">
        <input type="checkbox" formControlName="verified" />
        {{ 'I have verified this limit, for example with the maker of the case' | t }}
      </label>
      <div class="actions">
        <button class="button primary" [disabled]="busy()">{{ 'Save' | t }}</button>
        <button type="button" class="button" (click)="cancelled.emit()">
          {{ 'Cancel' | t }}
        </button>
      </div>
    </form>
  `,
  styles: `
    .check {
      display: flex;
      gap: 0.6rem;
      align-items: center;
      min-height: 2.75rem;
      margin: 0.5rem 0;
    }
  `,
})
export class DrawerForm implements OnInit {
  readonly settings = input.required<DrawerSettings>();
  readonly busy = input(false);
  readonly saved = output<DrawerSettings>();
  readonly cancelled = output();

  protected readonly form = new FormGroup({
    limit: kilogramsControl(Validators.required),
    verified: new FormControl(false, { nonNullable: true }),
    notes: new FormControl('', { nonNullable: true }),
  });

  ngOnInit(): void {
    const { limitGrams, limitVerified, notes } = this.settings();
    this.form.setValue({
      limit: limitGrams / 1000,
      verified: limitVerified,
      notes: notes ?? '',
    });
  }

  protected submit(): void {
    this.form.markAllAsTouched();
    if (this.form.valid) {
      const { limit, verified, notes } = this.form.getRawValue();
      this.saved.emit({
        limitGrams: inGrams(limit!),
        limitVerified: verified,
        notes: notes || null,
      });
    }
  }
}

/** Limits of one column. Whatever is left empty stays unknown and is not checked. */
@Component({
  selector: 'cv-column-form',
  imports: [Typed, TranslatePipe, ReactiveFormsModule],
  template: `
    <form cvTyped [formGroup]="form" (ngSubmit)="submit()">
      <p class="muted">
        {{ 'Fill in only what you have measured or verified. Empty means unknown.' | t }}
      </p>
      <div class="fields">
        <div class="field">
          <label for="column-weight">{{ 'Weight limit (kg)' | t }}</label>
          <input
            id="column-weight"
            type="number"
            inputmode="decimal"
            step="any"
            formControlName="weight"
          />
        </div>
        <div class="field">
          <label for="column-count">{{ 'How many cymbals fit?' | t }}</label>
          <input id="column-count" type="number" inputmode="numeric" formControlName="count" />
        </div>
        <div class="field">
          <label for="column-diameter">{{ 'Largest diameter (inches)' | t }}</label>
          <input
            id="column-diameter"
            type="number"
            inputmode="decimal"
            step="any"
            formControlName="diameter"
          />
        </div>
        <div class="field wide">
          <label for="column-notes">{{ 'Notes (optional)' | t }}</label>
          <textarea id="column-notes" formControlName="notes" maxlength="2000"></textarea>
        </div>
      </div>
      @if (form.touched && form.invalid) {
        <p class="notice error" role="alert">
          {{ 'Check the values: up to 1000 kg, up to 1000 cymbals, 4 to 80 inches.' | t }}
        </p>
      }
      <div class="actions">
        <button class="button primary" [disabled]="busy()">{{ 'Save' | t }}</button>
        <button type="button" class="button" (click)="cancelled.emit()">
          {{ 'Cancel' | t }}
        </button>
      </div>
    </form>
  `,
  styles: `
    .fields {
      margin-bottom: 1rem;
    }
  `,
})
export class ColumnForm implements OnInit {
  readonly limits = input.required<ColumnLimits>();
  readonly busy = input(false);
  readonly saved = output<ColumnLimits>();
  readonly cancelled = output();

  protected readonly form = new FormGroup({
    weight: kilogramsControl(),
    count: new FormControl<number | null>(null, [
      Validators.min(1),
      Validators.max(1000),
      Validators.pattern(/^\d+$/),
    ]),
    diameter: new FormControl<number | null>(null, [Validators.min(4), Validators.max(80)]),
    notes: new FormControl('', { nonNullable: true }),
  });

  ngOnInit(): void {
    const { maxWeightGrams, maxCymbals, maxDiameterInches, notes } = this.limits();
    this.form.setValue({
      weight: maxWeightGrams === null ? null : maxWeightGrams / 1000,
      count: maxCymbals,
      diameter: maxDiameterInches,
      notes: notes ?? '',
    });
  }

  protected submit(): void {
    this.form.markAllAsTouched();
    if (this.form.valid) {
      const { weight, count, diameter, notes } = this.form.getRawValue();
      this.saved.emit({
        maxWeightGrams: weight === null ? null : inGrams(weight),
        maxCymbals: count,
        maxDiameterInches: diameter,
        notes: notes || null,
      });
    }
  }
}
