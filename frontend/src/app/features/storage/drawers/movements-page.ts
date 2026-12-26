import { httpResource } from '@angular/common/http';
import { Component } from '@angular/core';
import { describeError } from '../../../core/api/problem';
import { TranslatePipe } from '../../../shared/i18n/i18n';
import { Movement } from './drawers.api';
import { MovementList } from './movement-list';

const SHOWN = 200;

/** What was done in the drawers. */
@Component({
  selector: 'cv-movements-page',
  imports: [MovementList, TranslatePipe],
  template: `
    <div class="page-head">
      <div>
        <h1>{{ 'Movements' | t }}</h1>
        <p class="muted">{{ 'Everything you confirmed in the drawers, newest first.' | t }}</p>
      </div>
    </div>
    @if (movements.error(); as problem) {
      <p class="notice error" role="alert">{{ describeError(problem) }}</p>
    } @else if (movements.hasValue()) {
      <section class="panel">
        @if (movements.value().length) {
          <cv-movement-list [movements]="movements.value()" [named]="true" />
          @if (movements.value().length === shown) {
            <p class="muted">
              {{ 'Only the last {0} are shown. Each cymbal keeps its whole history.' | t: shown }}
            </p>
          }
        } @else {
          <p class="muted">{{ 'Nothing has been stored in the drawers yet.' | t }}</p>
        }
      </section>
    } @else {
      <p class="muted" role="status">{{ 'Loading…' | t }}</p>
    }
  `,
})
export class MovementsPage {
  protected readonly describeError = describeError;
  protected readonly shown = SHOWN;
  protected readonly movements = httpResource<Movement[]>(
    () => `/api/storage/movements?count=${SHOWN}`,
  );
}
