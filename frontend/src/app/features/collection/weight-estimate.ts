import { httpResource } from '@angular/common/http';
import { Component, computed, inject, input, output, signal } from '@angular/core';
import { describeError } from '../../core/api/problem';
import { LocalNumberPipe, TranslatePipe, localNumber, t } from '../../shared/i18n/i18n';
import { CollectionApi, Cymbal, WeightEstimateView } from './collection.api';
import { WeightReasons } from './weight-reasons';

/** What a cymbal probably weighs. It only becomes its weight when the owner says so. */
@Component({
  selector: 'cv-weight-estimate',
  imports: [LocalNumberPipe, TranslatePipe, WeightReasons],
  template: `
    @if (view.error(); as problem) {
      <p class="error" role="alert">{{ describeError(problem) }}</p>
    } @else if (found(); as estimate) {
      <h3>{{ 'Estimated weight' | t }}</h3>
      @if (measured(); as grams) {
        <p>
          {{
            'The estimate would have been about {0} g. The scale says {1} g, a difference of {2} %.'
              | t: (estimate.likely | number) : (grams | number) : difference()
          }}
        </p>
      } @else {
        <p class="likely">{{ 'about {0} g' | t: (estimate.likely | number) }}</p>
        <cv-weight-reasons [estimate]="estimate" />
        <form (submit)="$event.preventDefault(); adopt(+grams.value)">
          <label for="estimated-weight">{{ 'Use it until you weigh it (grams)' | t }}</label>
          <input
            #grams
            id="estimated-weight"
            type="number"
            inputmode="numeric"
            min="1"
            max="100000"
            required
            [value]="estimate.likely"
          />
          <button type="submit" class="button" [disabled]="busy()">
            {{ 'Save as an estimate' | t }}
          </button>
        </form>
        <p class="muted">
          {{ 'It never counts against a limit, and clients never see it.' | t }}
        </p>
      }
    } @else if (view.hasValue() && !measured() && !cymbal().weightGrams) {
      <h3>{{ 'Estimated weight' | t }}</h3>
      <p class="muted">
        {{ 'There is too little to go by for an estimate.' | t }}
      </p>
    }
    @if (error(); as message) {
      <p class="error" role="alert">{{ message }}</p>
    }
  `,
  styles: `
    :host {
      display: grid;
      gap: 0.6rem;
    }
    h3 {
      margin: 1.25rem 0 0;
    }
    p {
      margin: 0;
    }
    .likely {
      font-size: 1.25rem;
      font-weight: 700;
    }
    form {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 0.5rem;
    }
    label {
      flex: 1 0 100%;
    }
    input {
      width: 8rem;
    }
  `,
})
export class WeightEstimatePanel {
  private readonly api = inject(CollectionApi);

  readonly cymbal = input.required<Cymbal>();
  /** The weight of the cymbal has changed. */
  readonly adopted = output();

  protected readonly describeError = describeError;
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly view = httpResource<WeightEstimateView>(
    () => `/api/cymbals/${this.cymbal().id}/weight-estimate`,
  );
  protected readonly found = computed(() => {
    const estimate = this.view.hasValue() ? this.view.value().estimate : null;
    const { weightGrams, weightSource } = this.cymbal();
    // It may come from a search at the registration, which only the owner's scale can improve on.
    const improves = estimate?.basis === 'SAME_MODEL' && estimate.likely !== weightGrams;
    return !weightGrams || weightSource === 'MEASURED' || improves ? estimate : null;
  });
  protected readonly measured = computed(() =>
    this.cymbal().weightSource === 'MEASURED' ? this.cymbal().weightGrams : null,
  );
  protected readonly difference = computed(() => {
    const grams = this.measured();
    const likely = this.found()?.likely;
    return grams && likely ? localNumber(Math.round((Math.abs(likely - grams) / grams) * 100)) : '';
  });

  protected async adopt(grams: number): Promise<void> {
    if (this.busy()) {
      return;
    }
    if (!Number.isInteger(grams) || grams < 1 || grams > 100_000) {
      this.error.set(t('Enter whole grams, from 1 to 100000.'));
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      await this.api.adoptEstimate(this.cymbal().id, grams);
      this.adopted.emit();
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      this.busy.set(false);
    }
  }
}
