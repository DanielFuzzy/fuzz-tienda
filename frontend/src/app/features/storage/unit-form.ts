import { Typed } from '../../shared/unsaved';
import { Component, OnInit, input, output } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { options } from '../collection/collection.api';
import { StorageUnit, UNIT_KINDS, UnitInput, UnitKind } from './storage.api';
import { TranslatePipe } from '../../shared/i18n/i18n';

/** Describes a storage unit. The page that shows it does the saving. */
@Component({
  selector: 'cv-unit-form',
  imports: [Typed, TranslatePipe, ReactiveFormsModule],
  template: `
    <form cvTyped [formGroup]="form" (ngSubmit)="submit()">
      <div class="fields">
        <div class="field">
          <label for="unit-name">{{ 'Name' | t }}</label>
          <input
            id="unit-name"
            formControlName="name"
            maxlength="120"
            [placeholder]="'Flight case' | t"
          />
          @if (form.controls.name.touched && form.controls.name.invalid) {
            <small class="invalid">{{ 'Give the unit a name.' | t }}</small>
          }
        </div>
        <div class="field">
          <label for="unit-kind">{{ 'Kind' | t }}</label>
          <select id="unit-kind" formControlName="kind">
            @for (item of kinds; track item.value) {
              <option [value]="item.value">{{ item.label }}</option>
            }
          </select>
        </div>
        <div class="field">
          <label for="unit-weight">{{ 'Weight limit in grams (optional)' | t }}</label>
          <input
            id="unit-weight"
            type="number"
            inputmode="numeric"
            formControlName="maxWeightGrams"
          />
          @if (form.controls.maxWeightGrams.touched && form.controls.maxWeightGrams.invalid) {
            <small class="invalid">{{ 'Enter whole grams, up to 1000000.' | t }}</small>
          }
        </div>
        <div class="field wide">
          <label for="unit-notes">{{ 'Notes (optional)' | t }}</label>
          <textarea id="unit-notes" formControlName="notes" maxlength="2000"></textarea>
        </div>
      </div>
      <ng-content />
      <div class="actions">
        <button class="button primary" [disabled]="busy()">
          {{ unit() ? ('Save unit' | t) : ('Add unit' | t) }}
        </button>
        <button type="button" class="button" (click)="cancelled.emit()">{{ 'Cancel' | t }}</button>
      </div>
    </form>
  `,
  styles: `
    .actions {
      margin-top: 1.25rem;
    }
  `,
})
export class UnitForm implements OnInit {
  readonly unit = input<StorageUnit>();
  readonly busy = input(false);
  readonly saved = output<UnitInput>();
  readonly cancelled = output<void>();

  protected readonly kinds = options(UNIT_KINDS);
  protected readonly form = new FormGroup({
    name: new FormControl('', { nonNullable: true, validators: Validators.required }),
    kind: new FormControl<UnitKind>('CASE', { nonNullable: true }),
    maxWeightGrams: new FormControl<number | null>(null, [
      Validators.min(1),
      Validators.max(1_000_000),
      Validators.pattern(/^\d+$/),
    ]),
    notes: new FormControl('', { nonNullable: true }),
  });

  ngOnInit(): void {
    const unit = this.unit();
    if (unit) {
      this.form.patchValue({ ...unit, notes: unit.notes ?? '' });
    }
  }

  protected submit(): void {
    this.form.markAllAsTouched();
    if (this.form.valid) {
      const value = this.form.getRawValue();
      this.saved.emit({ ...value, notes: value.notes || null });
    }
  }
}
