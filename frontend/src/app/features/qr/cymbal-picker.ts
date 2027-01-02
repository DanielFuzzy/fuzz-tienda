import { httpResource } from '@angular/common/http';
import { Component, input, output } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { debounceTime } from 'rxjs';
import { CymbalSummary, Page } from '../collection/collection.api';
import { Phrase, TranslatePipe, localNumber } from '../../shared/i18n/i18n';

export function nameOf(cymbal: CymbalSummary): string {
  const name = `${cymbal.manufacturerName} ${cymbal.productLine} ${cymbal.modelName}`;
  const nickname = cymbal.nickname ? ` (${cymbal.nickname})` : '';
  return `${name} ${localNumber(cymbal.diameterInches)}″${nickname}`;
}

/** Finds one cymbal of the collection by text. */
@Component({
  selector: 'cv-cymbal-picker',
  imports: [TranslatePipe, ReactiveFormsModule],
  template: `
    <div class="field">
      <label for="picker-search">{{ question() | t }}</label>
      <input id="picker-search" type="search" [formControl]="text" placeholder="Paiste 2002 18" />
    </div>
    @if (cymbals.hasValue()) {
      <ul>
        @for (cymbal of cymbals.value().items; track cymbal.id) {
          <li>
            <button type="button" class="text-button" (click)="picked.emit(cymbal)">
              {{ nameOf(cymbal) }}
            </button>
          </li>
        } @empty {
          <li class="muted">{{ 'No cymbals match.' | t }}</li>
        }
      </ul>
    } @else if (cymbals.error()) {
      <p class="muted" role="alert">{{ "The cymbals can't be loaded right now." | t }}</p>
    }
    @if (canCancel()) {
      <button type="button" class="button" (click)="cancelled.emit()">{{ 'Cancel' | t }}</button>
    }
  `,
  styles: `
    .field {
      max-width: 26rem;
    }
    ul {
      margin: 0.5rem 0;
      padding: 0;
      list-style: none;
    }
    .text-button {
      text-align: left;
    }
  `,
})
export class CymbalPicker {
  readonly question = input<Phrase>('Which cymbal gets this label?');
  readonly canCancel = input(true);
  readonly picked = output<CymbalSummary>();
  readonly cancelled = output<void>();

  protected readonly nameOf = nameOf;
  protected readonly text = new FormControl('', { nonNullable: true });
  private readonly query = toSignal(this.text.valueChanges.pipe(debounceTime(250)), {
    initialValue: '',
  });
  protected readonly cymbals = httpResource<Page<CymbalSummary>>(() => ({
    url: '/api/cymbals',
    params: { q: this.query(), size: 8 },
  }));
}
