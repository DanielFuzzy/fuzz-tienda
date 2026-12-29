import { httpResource } from '@angular/common/http';
import { Component, computed, inject, input, output, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { LocalNumberPipe, TranslatePipe, labels, localNumber, t } from '../../shared/i18n/i18n';
import { CollectionApi, Cymbal, WeightEstimateView } from './collection.api';

const BASIS = labels({
  SAME_MODEL: 'From cymbals of the same model that you have weighed.',
  SAME_LINE: 'From the same line in another size that you have weighed, adjusted to the size.',
  SAME_TYPE: 'From cymbals of the same type and nearly the same size that you have weighed.',
});
const CONFIDENCE = labels({
  GOOD: 'Good certainty',
  FAIR: 'Fair certainty',
  LOW: 'Little certainty',
});

/** What a cymbal probably weighs. It only becomes its weight when the owner says so. */
@Component({
  selector: 'cv-weight-estimate',
  imports: [LocalNumberPipe, RouterLink, TranslatePipe],
  template: `
    @if (view.error(); as problem) {
      <p class="error" role="alert">{{ describeError(problem) }}</p>
    } @else if (found(); as estimate) {
      <h3>{{ 'Estimated weight' | t }}</h3>
      @if (measured(); as grams) {
        <p>
          {{
            'Your other cymbals would have suggested about {0} g. The scale says {1} g, a difference of {2} %.'
              | t: (estimate.likely | number) : (grams | number) : difference()
          }}
        </p>
      } @else {
        <p class="range">
          <strong>{{ 'about {0} g' | t: (estimate.likely | number) }}</strong>
          <span>{{
            'probably {0} to {1} g' | t: (estimate.lowest | number) : (estimate.highest | number)
          }}</span>
        </p>
        <p class="muted">{{ certainty[estimate.confidence] }}. {{ basis[estimate.basis] }}</p>
        @if (estimate.contradictory) {
          <p class="muted">
            {{ 'These weights lie far apart, so weigh this one if you can.' | t }}
          </p>
        }
        <details>
          <summary>{{ 'What it is based on' | t }}</summary>
          <ul>
            @for (one of estimate.evidence; track one.id) {
              <li>
                <a [routerLink]="['/cymbals', one.id]">{{ one.name }}</a>
                {{ one.diameterInches | number }}″ · {{ one.grams | number }} g
              </li>
            }
          </ul>
        </details>
        @if (!taken()) {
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
        }
        <p class="muted">
          {{ 'It never counts against a limit, and clients never see it.' | t }}
        </p>
      }
    } @else if (view.hasValue() && !measured() && !cymbal().weightGrams) {
      <h3>{{ 'Estimated weight' | t }}</h3>
      <p class="muted">
        {{ 'Too few similar cymbals have been weighed to estimate this one.' | t }}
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
    p,
    ul {
      margin: 0;
    }
    .range {
      display: flex;
      flex-wrap: wrap;
      align-items: baseline;
      gap: 0.25rem 0.75rem;
    }
    strong {
      font-size: 1.25rem;
    }
    ul {
      padding: 0.5rem 0 0 1.1rem;
      overflow-wrap: anywhere;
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
  protected readonly basis = BASIS;
  protected readonly certainty = CONFIDENCE;
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly view = httpResource<WeightEstimateView>(
    () => `/api/cymbals/${this.cymbal().id}/weight-estimate`,
  );
  protected readonly found = computed(() =>
    this.view.hasValue() ? this.view.value().estimate : null,
  );
  protected readonly measured = computed(() =>
    this.cymbal().weightSource === 'MEASURED' ? this.cymbal().weightGrams : null,
  );
  protected readonly taken = computed(
    () =>
      this.cymbal().weightSource === 'ESTIMATED' &&
      this.cymbal().weightGrams === this.found()?.likely,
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
