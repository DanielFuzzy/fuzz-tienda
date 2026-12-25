import { httpResource } from '@angular/common/http';
import { Component, output } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { debounceTime } from 'rxjs';
import { CymbalSummary, Page } from '../collection/collection.api';
import { LocalNumberPipe, TranslatePipe } from '../../shared/i18n/i18n';

/** Finds one cymbal of the collection by text. */
@Component({
  selector: 'cv-cymbal-picker',
  imports: [TranslatePipe, LocalNumberPipe, ReactiveFormsModule],
  template: `
    <div class="field">
      <label for="picker-search">{{ 'Which cymbal gets this label?' | t }}</label>
      <input id="picker-search" type="search" [formControl]="text" placeholder="Paiste 2002 18" />
    </div>
    @if (cymbals.hasValue()) {
      <ul>
        @for (cymbal of cymbals.value().items; track cymbal.id) {
          <li>
            <button type="button" class="text-button" (click)="picked.emit(cymbal.id)">
              {{ cymbal.manufacturerName }} {{ cymbal.productLine }} {{ cymbal.modelName }}
              {{ cymbal.diameterInches | number }}″{{
                cymbal.nickname ? ' (' + cymbal.nickname + ')' : ''
              }}
            </button>
          </li>
        } @empty {
          <li class="muted">{{ 'No cymbals match.' | t }}</li>
        }
      </ul>
    } @else if (cymbals.error()) {
      <p class="muted" role="alert">{{ "The cymbals can't be loaded right now." | t }}</p>
    }
    <button type="button" class="button" (click)="cancelled.emit()">{{ 'Cancel' | t }}</button>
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
  readonly picked = output<string>();
  readonly cancelled = output<void>();

  protected readonly text = new FormControl('', { nonNullable: true });
  private readonly query = toSignal(this.text.valueChanges.pipe(debounceTime(250)), {
    initialValue: '',
  });
  protected readonly cymbals = httpResource<Page<CymbalSummary>>(() => ({
    url: '/api/cymbals',
    params: { q: this.query(), size: 8 },
  }));
}
