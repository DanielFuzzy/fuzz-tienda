import { Component, OnInit, effect, inject, input, output, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { describeError } from '../../core/api/problem';
import {
  CYMBAL_TYPES,
  CollectionApi,
  CymbalModel,
  CymbalType,
  Manufacturer,
  options,
} from './collection.api';
import { TranslatePipe, t } from '../../shared/i18n/i18n';

const NEW = 'new';

/** Values to begin with. Only what is known is present. */
export interface ModelSuggestion {
  manufacturer?: string;
  productLine?: string;
  name?: string;
  type?: CymbalType;
  diameterInches?: number;
  alloy?: string;
}

export function sameText(one: string, other: string): boolean {
  return one.trim().toLowerCase() === other.trim().toLowerCase();
}

/** Creates or edits a catalog model, and its manufacturer when that is new as well. */
@Component({
  selector: 'cv-model-editor',
  imports: [TranslatePipe, ReactiveFormsModule],
  template: `
    <form [formGroup]="form" (ngSubmit)="save()">
      @if (error(); as message) {
        <p class="notice error" role="alert">{{ message }}</p>
      }
      <div class="fields">
        <div class="field">
          <label for="model-manufacturer">{{ 'Manufacturer' | t }}</label>
          <select id="model-manufacturer" formControlName="manufacturerId">
            <option value="" disabled>{{ 'Choose a manufacturer' | t }}</option>
            @for (item of manufacturers(); track item.id) {
              <option [value]="item.id">{{ item.name }}</option>
            }
            <option value="new">{{ 'Add a manufacturer…' | t }}</option>
          </select>
        </div>
        @if (form.controls.manufacturerId.value === 'new') {
          <div class="field">
            <label for="model-new-manufacturer">{{ 'New manufacturer' | t }}</label>
            <input
              id="model-new-manufacturer"
              formControlName="newManufacturer"
              maxlength="120"
              placeholder="Paiste"
            />
          </div>
        }
        <div class="field">
          <label for="model-line">{{ 'Product line' | t }}</label>
          <input id="model-line" formControlName="productLine" maxlength="120" placeholder="2002" />
        </div>
        <div class="field">
          <label for="model-name">{{ 'Model name' | t }}</label>
          <input
            id="model-name"
            formControlName="name"
            maxlength="120"
            [placeholder]="'Medium' | t"
          />
        </div>
        <div class="field">
          <label for="model-type">{{ 'Type' | t }}</label>
          <select id="model-type" formControlName="type">
            @for (item of types; track item.value) {
              <option [value]="item.value">{{ item.label }}</option>
            }
          </select>
        </div>
        <div class="field">
          <label for="model-diameter">{{ 'Diameter (inches)' | t }}</label>
          <input
            id="model-diameter"
            type="number"
            inputmode="decimal"
            step="any"
            formControlName="diameterInches"
          />
        </div>
        <div class="field">
          <label for="model-alloy">{{ 'Alloy (optional)' | t }}</label>
          <input
            id="model-alloy"
            formControlName="alloy"
            maxlength="80"
            [placeholder]="'B8 bronze' | t"
          />
        </div>
      </div>
      <div class="actions">
        <button class="button primary" [disabled]="busy()">
          {{ model() ? ('Save model' | t) : ('Add model' | t) }}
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
export class ModelEditor implements OnInit {
  private readonly api = inject(CollectionApi);

  readonly manufacturers = input.required<Manufacturer[]>();
  /** The model to edit, or nothing to create one. */
  readonly model = input<CymbalModel>();
  readonly suggestion = input<ModelSuggestion>();
  /** Emits the id of the stored model. */
  readonly saved = output<string>();
  readonly cancelled = output<void>();

  protected readonly types = options(CYMBAL_TYPES);
  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly form = new FormGroup({
    manufacturerId: new FormControl('', { nonNullable: true, validators: Validators.required }),
    newManufacturer: new FormControl('', { nonNullable: true }),
    productLine: new FormControl('', { nonNullable: true, validators: Validators.required }),
    name: new FormControl('', { nonNullable: true, validators: Validators.required }),
    type: new FormControl<CymbalType>('CRASH', { nonNullable: true }),
    diameterInches: new FormControl<number | null>(null, [
      Validators.required,
      Validators.min(4),
      Validators.max(80),
    ]),
    alloy: new FormControl('', { nonNullable: true }),
  });

  /** A manufacturer stored by an attempt whose model was then rejected. */
  private createdManufacturer: { name: string; id: string } | null = null;

  constructor() {
    effect(() => {
      const suggestion = this.suggestion();
      if (suggestion) {
        const { manufacturer, ...others } = suggestion;
        this.form.patchValue(others);
        if (manufacturer) {
          const known = this.manufacturers().find((each) => sameText(each.name, manufacturer));
          this.form.patchValue(
            known
              ? { manufacturerId: known.id }
              : { manufacturerId: NEW, newManufacturer: manufacturer },
          );
        }
      }
    });
  }

  ngOnInit(): void {
    const model = this.model();
    if (model) {
      this.form.patchValue({ ...model, alloy: model.alloy ?? '' });
    }
  }

  /** What the form shows right now, valid or not. */
  current(): ModelSuggestion {
    const { manufacturerId, newManufacturer, ...others } = this.form.getRawValue();
    const manufacturer =
      manufacturerId === NEW
        ? newManufacturer
        : this.manufacturers().find((each) => each.id === manufacturerId)?.name;
    return { ...others, manufacturer, diameterInches: others.diameterInches ?? undefined };
  }

  protected async save(): Promise<void> {
    const value = this.form.getRawValue();
    const newName = value.newManufacturer.trim();
    if (this.form.invalid || (value.manufacturerId === NEW && !newName)) {
      this.error.set(
        t('Fill in the manufacturer, product line, model name and a diameter from 4 to 80 inches.'),
      );
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      const input = {
        manufacturerId:
          value.manufacturerId === NEW
            ? await this.storeManufacturer(newName)
            : value.manufacturerId,
        productLine: value.productLine,
        name: value.name,
        type: value.type,
        diameterInches: value.diameterInches!,
        alloy: value.alloy || null,
      };
      const model = this.model();
      if (model) {
        await this.api.updateModel(model.id, input);
      }
      this.saved.emit(model ? model.id : await this.api.createModel(input));
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
    }
  }

  private async storeManufacturer(name: string): Promise<string> {
    if (this.createdManufacturer?.name !== name) {
      const id = await this.api.createManufacturer({ name, country: null });
      this.createdManufacturer = { name, id };
    }
    return this.createdManufacturer!.id;
  }
}
