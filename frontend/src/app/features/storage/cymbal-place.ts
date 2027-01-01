import { httpResource } from '@angular/common/http';
import { Component, computed, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { TranslatePipe } from '../../shared/i18n/i18n';
import { CymbalInDrawers, describeIndex } from './drawers/drawers.api';
import { CymbalStorage as StorageOfCymbal, describePosition } from './storage.api';

/** The answer to a scan: where this cymbal is right now. Always asked from the storage. */
@Component({
  selector: 'cv-cymbal-place',
  imports: [RouterLink, TranslatePipe],
  template: `
    <section aria-labelledby="place-heading">
      <h2 id="place-heading">{{ 'Where it is now' | t }}</h2>
      @if (problem(); as failure) {
        <p role="alert">{{ describeError(failure) }}</p>
      } @else if (drawers.hasValue() && stacks.hasValue()) {
        @if (drawers.value().place; as place) {
          <p class="place">
            {{ 'Flight case {0} · Column C{1}' | t: place.drawerNumber : place.compartment }}
          </p>
          <p class="detail">
            {{ describeIndex(place.frontToBack, place.cymbalsInCompartment - 1) }}.
            <a
              routerLink="/storage"
              [queryParams]="{ drawer: place.drawerNumber, column: place.compartment }"
              >{{ 'Show me' | t }}</a
            >
          </p>
        } @else if (stacks.value().location; as place) {
          <p class="place">{{ place.unitName }} · {{ place.stackName }}</p>
          <p class="detail">
            {{ describePosition(place.position, place.stackSize - 1) }}.
            <a routerLink="/storage/other">{{ 'Show me' | t }}</a>
          </p>
        } @else if (drawers.value().takenOut; as out) {
          <p class="place">{{ 'Taken out for now' | t }}</p>
          <p>
            {{
              'It belongs in flight case {0}, column C{1}.' | t: out.drawerNumber : out.compartment
            }}
          </p>
        } @else {
          <p class="place">{{ 'No storage place' | t }}</p>
          <p>{{ 'It has not been put away.' | t }}</p>
        }
      } @else {
        <p role="status">{{ 'Loading…' | t }}</p>
      }
    </section>
  `,
  styles: `
    :host {
      display: block;
      margin-bottom: 1.25rem;
    }
    :host([hidden]) {
      display: none;
    }
    section {
      padding: 1rem 1.25rem;
      border-left: 4px solid var(--bronze);
      border-radius: var(--radius);
      background: var(--surface);
    }
    h2 {
      margin: 0;
      font-size: 1rem;
    }
    p {
      margin: 0.25rem 0 0;
    }
    .detail::first-letter {
      text-transform: uppercase;
    }
    .place {
      font-size: clamp(1.35rem, 5vw, 1.8rem);
      font-weight: 700;
      line-height: 1.2;
    }
  `,
})
export class CymbalPlace {
  readonly cymbalId = input.required<string>();
  /** Archiving frees the place on the server, so a change of state needs a fresh answer. */
  readonly archived = input(false);

  protected readonly describeError = describeError;
  protected readonly describeIndex = describeIndex;
  protected readonly describePosition = describePosition;

  protected readonly drawers = httpResource<CymbalInDrawers>(() => this.ask('drawer'));
  protected readonly stacks = httpResource<StorageOfCymbal>(() => this.ask('storage'));
  protected readonly problem = computed(() => this.drawers.error() ?? this.stacks.error());

  /** Known, and there is none. */
  readonly homeless = computed(
    () =>
      this.drawers.hasValue() &&
      this.stacks.hasValue() &&
      !this.drawers.value().place &&
      !this.drawers.value().takenOut &&
      !this.stacks.value().location,
  );

  /** After the owner confirmed a movement elsewhere on the page. */
  reload(): void {
    this.drawers.reload();
    this.stacks.reload();
  }

  private ask(about: 'drawer' | 'storage'): { url: string } {
    this.archived();
    return { url: `/api/cymbals/${this.cymbalId()}/${about}` };
  }
}
