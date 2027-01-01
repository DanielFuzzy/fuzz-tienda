import { Typed } from '../../shared/unsaved';
import { Component, OnInit, input, output, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { CYMBAL_TYPES, CymbalType, options } from '../collection/collection.api';
import { Stack, StackInput } from './storage.api';
import { TranslatePipe } from '../../shared/i18n/i18n';

/** Describes what fits in a stack. The page that shows it does the saving. */
@Component({
  selector: 'cv-stack-form',
  imports: [Typed, TranslatePipe, ReactiveFormsModule],
  template: `
    <form cvTyped [formGroup]="form" (ngSubmit)="submit()">
      <div class="fields">
        <div class="field">
          <label for="stack-name">{{ 'Stack name' | t }}</label>
          <input
            id="stack-name"
            formControlName="name"
            maxlength="120"
            [placeholder]="'Main' | t"
          />
          @if (form.controls.name.touched && form.controls.name.invalid) {
            <small class="invalid">{{ 'Give the stack a name.' | t }}</small>
          }
        </div>
        <div class="field">
          <label for="stack-count">{{ 'How many cymbals fit?' | t }}</label>
          <input id="stack-count" type="number" inputmode="numeric" formControlName="maxCymbals" />
          @if (form.controls.maxCymbals.touched && form.controls.maxCymbals.invalid) {
            <small class="invalid">{{ 'Enter a number from 1 to 100.' | t }}</small>
          }
        </div>
        <div class="field">
          <label for="stack-diameter">{{ 'Largest diameter in inches (optional)' | t }}</label>
          <input
            id="stack-diameter"
            type="number"
            inputmode="decimal"
            step="any"
            formControlName="maxDiameterInches"
          />
          @if (form.controls.maxDiameterInches.touched && form.controls.maxDiameterInches.invalid) {
            <small class="invalid">{{ 'Enter 4 to 80 inches.' | t }}</small>
          }
        </div>
        <fieldset class="wide">
          <legend>{{ 'Reserved for (none means any type)' | t }}</legend>
          @for (type of types; track type.value) {
            <label>
              <input
                type="checkbox"
                [checked]="allowed().includes(type.value)"
                (change)="toggle(type.value)"
              />
              {{ type.label }}
            </label>
          }
        </fieldset>
        <div class="field wide">
          <label for="stack-notes">{{ 'Notes (optional)' | t }}</label>
          <textarea id="stack-notes" formControlName="notes" maxlength="2000"></textarea>
        </div>
      </div>
      <div class="actions">
        <button class="button primary" [disabled]="busy()">
          {{ stack() ? ('Save stack' | t) : ('Add stack' | t) }}
        </button>
        <button type="button" class="button" (click)="cancelled.emit()">{{ 'Cancel' | t }}</button>
      </div>
    </form>
  `,
  styles: `
    .actions {
      margin-top: 1.25rem;
    }
    fieldset {
      display: flex;
      flex-wrap: wrap;
      gap: 0.25rem 1.25rem;
      min-width: 0;
      margin: 0;
      padding: 0;
      border: 0;
    }
    legend {
      padding: 0;
      font-size: 0.9375rem;
      font-weight: 600;
    }
    fieldset label {
      display: flex;
      align-items: center;
      gap: 0.4rem;
      min-height: 2.25rem;
    }
    fieldset input {
      width: 1.2rem;
      height: 1.2rem;
      accent-color: var(--bronze);
    }
  `,
})
export class StackForm implements OnInit {
  readonly stack = input<Stack>();
  readonly busy = input(false);
  readonly saved = output<StackInput>();
  readonly cancelled = output<void>();

  protected readonly types = options(CYMBAL_TYPES);
  protected readonly allowed = signal<CymbalType[]>([]);
  protected readonly form = new FormGroup({
    name: new FormControl('', { nonNullable: true, validators: Validators.required }),
    maxCymbals: new FormControl<number | null>(null, [
      Validators.required,
      Validators.min(1),
      Validators.max(100),
      Validators.pattern(/^\d+$/),
    ]),
    maxDiameterInches: new FormControl<number | null>(null, [
      Validators.min(4),
      Validators.max(80),
    ]),
    notes: new FormControl('', { nonNullable: true }),
  });

  ngOnInit(): void {
    const stack = this.stack();
    if (stack) {
      this.form.patchValue({ ...stack, notes: stack.notes ?? '' });
      this.allowed.set(stack.allowedTypes);
    }
  }

  protected toggle(type: CymbalType): void {
    this.allowed.update((all) =>
      all.includes(type) ? all.filter((other) => other !== type) : [...all, type],
    );
  }

  protected submit(): void {
    this.form.markAllAsTouched();
    if (this.form.valid) {
      const value = this.form.getRawValue();
      this.saved.emit({
        name: value.name,
        maxCymbals: value.maxCymbals!,
        maxDiameterInches: value.maxDiameterInches,
        allowedTypes: this.allowed(),
        notes: value.notes || null,
      });
    }
  }
}
