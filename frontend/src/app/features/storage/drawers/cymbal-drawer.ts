import { httpResource } from '@angular/common/http';
import { Component, inject, input, output, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../../core/api/problem';
import { TranslatePipe } from '../../../shared/i18n/i18n';
import { CymbalInDrawers, DrawersApi, describeIndex } from './drawers.api';
import { MovementList } from './movement-list';

/** Where a cymbal stands in the drawers, how to get it out, and what was done with it. */
@Component({
  selector: 'cv-cymbal-drawer',
  imports: [MovementList, RouterLink, TranslatePipe],
  template: `
    <section class="panel" id="drawer" aria-labelledby="drawer-heading">
      <h2 id="drawer-heading">{{ 'Place in the drawers' | t }}</h2>
      @if (error(); as message) {
        <p class="notice error" role="alert">{{ message }}</p>
      }
      @if (state.error(); as problem) {
        <p class="notice error" role="alert">{{ describeError(problem) }}</p>
      } @else if (state.hasValue()) {
        @let now = state.value();
        @if (now.place; as place) {
          <p>
            <strong>{{ 'Drawer {0}, C{1}' | t: place.drawerNumber : place.compartment }}</strong>,
            {{ describeIndex(place.frontToBack, place.cymbalsInCompartment - 1) }}.
            <a
              routerLink="/storage"
              [queryParams]="{ drawer: place.drawerNumber, column: place.compartment }"
              >{{ 'See it in the drawer' | t }}</a
            >
          </p>
          @if (takingOut()) {
            @if (place.inFront.length) {
              <p>
                {{
                  'Move aside what is in front first ({0}), then put it back:'
                    | t: place.inFront.length
                }}
              </p>
              <ol>
                @for (other of place.inFront; track other.id) {
                  <li>{{ other.displayName }}</li>
                }
              </ol>
            } @else {
              <p>{{ 'It is at the front. Nothing has to be moved.' | t }}</p>
            }
            <div class="field">
              <label for="take-out-reason">{{ 'Reason (optional)' | t }}</label>
              <input id="take-out-reason" #reason maxlength="500" />
            </div>
            <div class="actions">
              <button
                type="button"
                class="button primary"
                [disabled]="busy()"
                (click)="takeOut(place.drawerVersion, reason.value)"
              >
                {{ 'I took it out' | t }}
              </button>
              <button type="button" class="button" (click)="takingOut.set(false)">
                {{ 'Cancel' | t }}
              </button>
            </div>
          } @else {
            <div class="actions">
              <button type="button" class="button" (click)="takingOut.set(true)">
                {{ 'Take it out' | t }}
              </button>
              @if (!readOnly()) {
                <a class="button" [routerLink]="['/storage/place', cymbalId()]">{{
                  'Move it' | t
                }}</a>
              }
            </div>
          }
        } @else {
          @if (now.takenOut; as out) {
            <p>
              {{
                'Out for now. Its place is drawer {0}, C{1}.'
                  | t: out.drawerNumber : out.compartment
              }}
            </p>
            <div class="actions">
              <button
                type="button"
                class="button primary"
                [disabled]="busy()"
                (click)="putBack(out.drawerVersion)"
              >
                {{ "It's back in its place" | t }}
              </button>
              <a class="button" [routerLink]="['/storage/place', cymbalId()]">{{
                'Another place' | t
              }}</a>
            </div>
          } @else {
            <p class="muted">{{ 'Not in a drawer.' | t }}</p>
            @if (!readOnly()) {
              <a class="button primary" [routerLink]="['/storage/place', cymbalId()]">{{
                'Find a place' | t
              }}</a>
            }
          }
        }
        @if (now.movements.length) {
          <h3>{{ 'What was done with it' | t }}</h3>
          <cv-movement-list [movements]="now.movements" />
        }
      } @else {
        <p class="muted" role="status">{{ 'Loading…' | t }}</p>
      }
    </section>
  `,
  styles: `
    h3 {
      margin: 1.5rem 0 0.25rem;
    }
    .field {
      margin: 0.75rem 0;
    }
  `,
})
export class CymbalDrawer {
  private readonly api = inject(DrawersApi);

  readonly cymbalId = input.required<string>();
  readonly readOnly = input(false);
  readonly changed = output<void>();

  protected readonly describeError = describeError;
  protected readonly describeIndex = describeIndex;
  protected readonly state = httpResource<CymbalInDrawers>(() => {
    // Archiving frees the place on the server, so a change of state needs a fresh answer.
    this.readOnly();
    return { url: `/api/cymbals/${this.cymbalId()}/drawer` };
  });
  protected readonly takingOut = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected takeOut(version: number, reason: string): Promise<void> {
    return this.run(() => this.api.confirmTakenOut(this.cymbalId(), version, reason || null));
  }

  protected putBack(version: number): Promise<void> {
    return this.run(() => this.api.confirmReturned(this.cymbalId(), version));
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await action();
    } catch (error) {
      this.error.set(describeError(error));
    } finally {
      // Also after a failure: the picture may be outdated.
      this.takingOut.set(false);
      this.state.reload();
      this.changed.emit();
      this.busy.set(false);
    }
  }
}
