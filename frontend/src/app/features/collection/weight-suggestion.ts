import { httpResource } from '@angular/common/http';
import { Signal, computed, effect, signal } from '@angular/core';
import { WeightEstimate, WeightSuggestion } from './collection.api';

/** What names a model. Only the alloy may be missing. */
export interface NamedModel {
  manufacturer: string;
  productLine: string;
  name: string;
  type: string;
  diameterInches: string;
  alloy: string | null;
}

export interface SuggestedWeight {
  estimate: Signal<WeightEstimate | null>;
  searching: Signal<boolean>;
  /** The estimate had to do without the web. */
  offline: Signal<boolean>;
}

/** Long enough to type the next letter: every question can start a search that costs money. */
const STILL_TYPING = 1200;

/**
 * Asks for the best weight as soon as a model is named completely, and again when it changes.
 *
 * @param typing whether the owner is typing one of the names
 */
export function suggestedWeight(
  model: () => NamedModel | null,
  typing: () => boolean = () => false,
): SuggestedWeight {
  // As text, because equal models are different objects.
  const wanted = computed(() => {
    const named = model();
    const size = Number(named?.diameterInches);
    const { alloy, ...needed } = named ?? { alloy: null };
    const complete = named && size >= 4 && size <= 80 && Object.values(needed).every(Boolean);
    return complete ? JSON.stringify({ ...needed, alloy }) : null;
  });
  const asked = signal<string | null>(null);
  effect((onCleanup) => {
    const next = wanted();
    if (next && typing()) {
      const timer = setTimeout(() => asked.set(next), STILL_TYPING);
      onCleanup(() => clearTimeout(timer));
    } else {
      asked.set(next);
    }
  });
  const answer = httpResource<WeightSuggestion>(() => {
    const body = asked();
    return body
      ? { url: '/api/weight-suggestions', method: 'POST', body: JSON.parse(body) }
      : undefined;
  });
  const current = computed(() =>
    wanted() && wanted() === asked() && answer.hasValue() ? answer.value() : null,
  );
  return {
    estimate: computed(() => current()?.estimate ?? null),
    searching: computed(() => !!wanted() && (wanted() !== asked() || answer.isLoading())),
    offline: computed(() => current()?.searched === false),
  };
}
