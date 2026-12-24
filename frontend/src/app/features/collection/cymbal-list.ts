import { DecimalPipe } from '@angular/common';
import { Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Disc } from '../../shared/disc';
import { CYMBAL_TYPES, CymbalSummary, GRADES } from './collection.api';

@Component({
  selector: 'cv-cymbal-list',
  imports: [DecimalPipe, Disc, RouterLink],
  template: `
    <ul>
      @for (cymbal of cymbals(); track cymbal.id) {
        <li>
          <a [routerLink]="['/cymbals', cymbal.id]">
            <cv-disc [inches]="cymbal.diameterInches" />
            <span class="text">
              <strong>
                {{ cymbal.manufacturerName }} {{ cymbal.productLine }} {{ cymbal.modelName }}
              </strong>
              <span>{{ cymbal.diameterInches | number }}″ {{ types[cymbal.type] }}</span>
              @if (cymbal.nickname || cymbal.serialNumber) {
                <span class="muted">{{ cymbal.nickname || cymbal.serialNumber }}</span>
              }
              <span class="muted">{{
                cymbal.currentGrade ? grades[cymbal.currentGrade] : 'Condition not assessed'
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
  protected readonly types = CYMBAL_TYPES;
  protected readonly grades = GRADES;
}
