import { Component, computed, input } from '@angular/core';
import { FormArray, FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { AssessmentInput, DEFECTS, DefectType, GRADES, Grade, options } from './collection.api';
import { TranslatePipe } from '../../shared/i18n/i18n';

type DefectGroup = FormGroup<{
  type: FormControl<DefectType>;
  description: FormControl<string>;
}>;

export type AssessmentGroup = ReturnType<typeof assessmentGroup>;

/** The owner's own calendar date, not the UTC one. */
export function today(now = new Date()): string {
  const pad = (value: number) => String(value).padStart(2, '0');
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
}

export function assessmentGroup() {
  return new FormGroup({
    assessedOn: new FormControl(today(), { nonNullable: true, validators: Validators.required }),
    grade: new FormControl<Grade | ''>('', { nonNullable: true, validators: Validators.required }),
    defects: new FormArray<DefectGroup>([]),
    notes: new FormControl('', { nonNullable: true, validators: Validators.maxLength(4000) }),
  });
}

export function defectGroup(type: DefectType, description: string): DefectGroup {
  return new FormGroup({
    type: new FormControl(type, { nonNullable: true }),
    description: new FormControl(description, { nonNullable: true }),
  });
}

/** Reads a valid group. */
export function assessmentInput(group: AssessmentGroup): AssessmentInput {
  const value = group.getRawValue();
  return {
    assessedOn: value.assessedOn,
    grade: value.grade as Grade,
    defects: value.defects.map((d) => ({ type: d.type, description: d.description || null })),
    notes: value.notes || null,
  };
}

/** Fields of a condition assessment, for use inside a parent form. */
@Component({
  selector: 'cv-assessment-fields',
  imports: [TranslatePipe, ReactiveFormsModule],
  template: `
    <div class="fields" [formGroup]="group()">
      <div class="field">
        <label for="assessed-on">{{ 'Assessed on' | t }}</label>
        <input id="assessed-on" type="date" formControlName="assessedOn" [max]="latest" />
      </div>
      <div class="field">
        <label for="assessed-grade">{{ 'Overall condition' | t }}</label>
        <select id="assessed-grade" formControlName="grade">
          <option value="" disabled>{{ 'Choose a grade' | t }}</option>
          @for (item of grades; track item.value) {
            <option [value]="item.value">{{ item.label }}</option>
          }
        </select>
        @if (group().controls.grade.touched && group().controls.grade.invalid) {
          <small class="invalid">{{ 'Choose a grade.' | t }}</small>
        }
      </div>
      <fieldset class="wide" formArrayName="defects">
        <legend>{{ 'Damage' | t }}</legend>
        <p class="muted">
          {{ 'Patina and lathing marks are normal. Leave them for the notes.' | t }}
        </p>
        @for (defect of defects().controls; track defect; let i = $index) {
          <div class="defect" [formGroupName]="i">
            <div class="field">
              <label [for]="'defect-type-' + i">{{ 'Kind' | t }}</label>
              <select [id]="'defect-type-' + i" formControlName="type">
                @for (item of kinds; track item.value) {
                  <option [value]="item.value">{{ item.label }}</option>
                }
              </select>
            </div>
            <div class="field">
              <label [for]="'defect-text-' + i">{{ 'Where and how large' | t }}</label>
              <input [id]="'defect-text-' + i" formControlName="description" maxlength="500" />
            </div>
            <button type="button" class="text-button" (click)="defects().removeAt(i)">
              {{ 'Remove' | t }}
            </button>
          </div>
        }
        <button type="button" class="button" (click)="addDefect()">{{ 'Add damage' | t }}</button>
      </fieldset>
      <div class="field wide">
        <label for="assessment-notes">{{ 'Condition notes' | t }}</label>
        <textarea id="assessment-notes" formControlName="notes" maxlength="4000"></textarea>
      </div>
    </div>
  `,
  styles: `
    fieldset {
      min-width: 0;
      margin: 0;
      padding: 0;
      border: 0;
    }
    legend {
      padding: 0;
      font-weight: 600;
    }
    fieldset p {
      margin: 0 0 0.75rem;
    }
    .defect {
      display: grid;
      grid-template-columns: minmax(8rem, 1fr) 2fr auto;
      align-items: end;
      gap: 0.75rem;
      margin-bottom: 0.75rem;
    }
    @media (max-width: 44rem) {
      .defect {
        grid-template-columns: 1fr;
      }
    }
  `,
})
export class AssessmentFields {
  readonly group = input.required<AssessmentGroup>();
  protected readonly defects = computed(() => this.group().controls.defects);
  protected readonly grades = options(GRADES);
  protected readonly kinds = options(DEFECTS);
  protected readonly latest = today();

  protected addDefect(): void {
    this.defects().push(defectGroup('CRACK', ''));
  }
}
