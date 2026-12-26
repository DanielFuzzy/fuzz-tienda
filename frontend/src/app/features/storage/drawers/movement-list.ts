import { Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { FromServerPipe, LocalDatePipe, TranslatePipe } from '../../../shared/i18n/i18n';
import { MOVEMENT_KINDS, Movement } from './drawers.api';

/** Confirmed movements, newest first. */
@Component({
  selector: 'cv-movement-list',
  imports: [FromServerPipe, LocalDatePipe, RouterLink, TranslatePipe],
  template: `
    <ol>
      @for (movement of movements(); track $index) {
        <li>
          <div>
            @if (named()) {
              <a [routerLink]="['/cymbals', movement.cymbal.id]">{{
                movement.cymbal.displayName
              }}</a>
            }
            <div>
              <strong>{{ kinds[movement.kind] }}</strong>
              @if (movement.from; as from) {
                {{ from.unitName | fromServer }}, {{ from.placeName }}
              }
              @if (movement.to; as to) {
                {{ movement.from ? '→' : '' }} {{ to.unitName | fromServer }}, {{ to.placeName }}
                @if (to.frontToBack !== null) {
                  <span class="muted">{{ 'no. {0} from the front' | t: to.frontToBack + 1 }}</span>
                }
              }
            </div>
            @if (movement.reason) {
              <div class="muted">{{ movement.reason }}</div>
            }
          </div>
          <time class="muted" [attr.datetime]="movement.occurredAt">{{
            movement.occurredAt | date: 'medium'
          }}</time>
        </li>
      }
    </ol>
  `,
  styles: `
    ol {
      margin: 0;
      padding: 0;
      list-style: none;
    }
    li {
      display: flex;
      flex-wrap: wrap;
      justify-content: space-between;
      gap: 0.25rem 1.5rem;
      padding: 0.6rem 0;
      border-top: 1px solid var(--line);
      overflow-wrap: anywhere;
    }
    time {
      font-size: 0.875rem;
    }
  `,
})
export class MovementList {
  readonly movements = input.required<Movement[]>();
  /** Whether each entry says which cymbal it is about. */
  readonly named = input(false);
  protected readonly kinds = MOVEMENT_KINDS;
}
