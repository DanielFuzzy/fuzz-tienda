import { Component, computed, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { LocalNumberPipe, TranslatePipe, labels, t } from '../../shared/i18n/i18n';
import { THICKNESSES, WeightEstimate } from './collection.api';

const CONFIDENCE = labels({
  GOOD: 'Good certainty',
  FAIR: 'Fair certainty',
  LOW: 'Little certainty',
});

/** How accurate an estimated weight is, and where it comes from. */
@Component({
  selector: 'cv-weight-reasons',
  imports: [LocalNumberPipe, RouterLink, TranslatePipe],
  template: `
    @let shown = estimate();
    <p>
      <strong>± {{ shown.marginPercent }} %</strong>
      {{ 'probably {0} to {1} g' | t: (shown.lowest | number) : (shown.highest | number) }}.
      {{ certainty[shown.confidence] }}.
    </p>
    <p class="muted">{{ basis() }}</p>
    @if (shown.contradictory) {
      <p class="muted">{{ 'These weights lie far apart, so weigh this one if you can.' | t }}</p>
    }
    @if (shown.sources.length || shown.own.length) {
      <details>
        <summary>{{ 'What it is based on' | t }}</summary>
        <ul>
          @for (page of shown.sources; track page.url) {
            <li>
              <a [href]="page.url" target="_blank" rel="noopener noreferrer">{{
                host(page.url)
              }}</a>
              · {{ page.grams | number }} g
            </li>
          }
          @for (one of shown.own; track one.id) {
            <li>
              <a [routerLink]="['/cymbals', one.id]">{{ one.name }}</a>
              {{ one.diameterInches | number }}″ · {{ one.grams | number }} g
            </li>
          }
        </ul>
      </details>
    }
  `,
  styles: `
    :host {
      display: grid;
      gap: 0.35rem;
    }
    p,
    ul {
      margin: 0;
    }
    ul {
      padding: 0.5rem 0 0 1.1rem;
      overflow-wrap: anywhere;
    }
  `,
})
export class WeightReasons {
  readonly estimate = input.required<WeightEstimate>();

  protected readonly certainty = CONFIDENCE;
  protected readonly basis = computed(() => {
    const { basis, thickness } = this.estimate();
    switch (basis) {
      case 'SAME_MODEL':
        return t('From cymbals of the same model that you have weighed.');
      case 'PUBLISHED':
        return t('Stated on the web for this model and size.');
      case 'SAME_LINE':
        return t('From the same line in another size that you have weighed, adjusted to the size.');
      case 'CALCULATED':
        return thickness
          ? t(
              'Calculated from the material, the size and the thickness: {0}.',
              THICKNESSES[thickness],
            )
          : t('Calculated from the material, the size and the usual thickness of this type.');
    }
  });

  protected host(url: string): string {
    return URL.canParse(url) ? new URL(url).hostname.replace(/^www\./, '') : url;
  }
}
