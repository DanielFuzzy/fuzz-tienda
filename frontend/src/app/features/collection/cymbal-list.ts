import { httpResource } from '@angular/common/http';
import { Component, computed, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Disc } from '../../shared/disc';
import { Cover } from '../media/media.api';
import { CYMBAL_TYPES, CymbalSummary, GRADES } from './collection.api';
import { LocalNumberPipe, TranslatePipe } from '../../shared/i18n/i18n';

@Component({
  selector: 'cv-cymbal-list',
  imports: [TranslatePipe, LocalNumberPipe, Disc, RouterLink],
  template: `
    <ul>
      @for (cymbal of cymbals(); track cymbal.id) {
        <li>
          <a [routerLink]="['/cymbals', cymbal.id]">
            @if (photos().get(cymbal.id); as photo) {
              <img [src]="photo" alt="" />
            } @else {
              <cv-disc [inches]="cymbal.diameterInches" />
            }
            <span class="text">
              <strong>
                {{ cymbal.manufacturerName }} {{ cymbal.productLine }} {{ cymbal.modelName }}
              </strong>
              <span>{{ cymbal.diameterInches | number }}″ {{ types[cymbal.type] }}</span>
              @if (cymbal.nickname || cymbal.serialNumber) {
                <span class="muted">{{ cymbal.nickname || cymbal.serialNumber }}</span>
              }
              <span class="muted">{{
                cymbal.currentGrade ? grades[cymbal.currentGrade] : ('Condition not assessed' | t)
              }}</span>
            </span>
          </a>
        </li>
      }
    </ul>
  `,
  styles: `
    ul {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(min(100%, 19rem), 1fr));
      gap: 0.75rem;
      margin: 0;
      padding: 0;
      list-style: none;
    }
    a {
      display: flex;
      align-items: center;
      gap: 1rem;
      height: 100%;
      padding: 1rem;
      border: 1px solid transparent;
      border-radius: var(--radius);
      background: var(--surface);
      color: inherit;
      text-decoration: none;
    }
    img {
      flex: none;
      width: 4.5rem;
      height: 4.5rem;
      border-radius: var(--radius);
      object-fit: cover;
    }
    a:hover {
      border-color: var(--bronze);
    }
    .text {
      display: grid;
      min-width: 0;
      overflow-wrap: anywhere;
    }
    strong {
      line-height: 1.25;
    }
  `,
})
export class CymbalList {
  readonly cymbals = input.required<CymbalSummary[]>();
  private readonly covers = httpResource<Cover[]>(() => {
    const ids = this.cymbals().map((cymbal) => cymbal.id);
    return ids.length ? `/api/media/covers?cymbalIds=${ids.join(',')}` : undefined;
  });
  /** Thumbnails by cymbal. While they load, or if they can't, the discs stay. */
  protected readonly photos = computed(
    () =>
      new Map(
        this.covers.hasValue() ? this.covers.value().map((c) => [c.cymbalId, c.thumbnail]) : [],
      ),
  );
  protected readonly types = CYMBAL_TYPES;
  protected readonly grades = GRADES;
}
