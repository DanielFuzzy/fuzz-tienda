import { httpResource } from '@angular/common/http';
import { Component, computed, input, model } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Disc } from '../../shared/disc';
import { LocalNumberPipe, TranslatePipe } from '../../shared/i18n/i18n';
import { formatMoney } from '../../shared/money';
import { Cover } from '../media/media.api';
import { CYMBAL_TYPES, CymbalSummary, GRADES } from './collection.api';
import { Place, SELLING_STATES, Selling } from './selling';

/** The collection with what matters for selling. On a phone each row becomes a card. */
@Component({
  selector: 'cv-cymbal-table',
  imports: [Disc, LocalNumberPipe, RouterLink, TranslatePipe],
  template: `
    <table>
      <thead>
        <tr>
          <th class="pick">
            <input
              type="checkbox"
              [attr.aria-label]="'Choose all on this page' | t"
              [checked]="allChosen()"
              (change)="chooseAll()"
            />
          </th>
          <th colspan="2">{{ 'Cymbal' | t }}</th>
          <th>{{ 'Condition' | t }}</th>
          <th class="price">{{ 'Price' | t }}</th>
          <th>{{ 'Sale' | t }}</th>
          <th>{{ 'Place' | t }}</th>
        </tr>
      </thead>
      <tbody>
        @for (cymbal of cymbals(); track cymbal.id) {
          @let sale = selling().get(cymbal.id);
          @let name = nameOf(cymbal);
          <tr [class.chosen]="chosen().has(cymbal.id)">
            <td class="pick">
              <input
                type="checkbox"
                [attr.aria-label]="'Choose {0}' | t: name"
                [checked]="chosen().has(cymbal.id)"
                (change)="choose(cymbal.id)"
              />
            </td>
            <td class="picture">
              @if (photos().get(cymbal.id); as photo) {
                <img [src]="photo" alt="" loading="lazy" />
              } @else {
                <cv-disc [inches]="cymbal.diameterInches" />
              }
            </td>
            <td class="name">
              <a [routerLink]="['/cymbals', cymbal.id]">{{ name }}</a>
              <span>
                {{ cymbal.diameterInches | number }}″ {{ types[cymbal.type] }}
                @if (cymbal.nickname || cymbal.serialNumber) {
                  <span class="muted">· {{ cymbal.nickname || cymbal.serialNumber }}</span>
                }
              </span>
            </td>
            <td [class.muted]="!cymbal.currentGrade">
              {{ cymbal.currentGrade ? grades[cymbal.currentGrade] : ('Not assessed' | t) }}
            </td>
            <td class="price">
              @if (sale?.price; as price) {
                {{ formatMoney(price) }}
              } @else if (sale) {
                <span class="muted">{{ 'No price' | t }}</span>
              }
            </td>
            <td>
              @if (sale) {
                <span class="state" [class]="sale.availability.toLowerCase()">{{
                  states[sale.availability]
                }}</span>
              }
            </td>
            <td>
              @if (places(); as all) {
                @if (all.get(cymbal.id); as place) {
                  {{ place.name }}
                } @else if (cymbal.status === 'IN_COLLECTION') {
                  <span class="muted">{{ 'No place' | t }}</span>
                }
              }
            </td>
          </tr>
        }
      </tbody>
    </table>
  `,
  styles: `
    table {
      width: 100%;
      border-collapse: collapse;
    }
    th {
      padding: 0.5rem 0.75rem;
      color: var(--ink-muted);
      font-size: 0.875rem;
      font-weight: 600;
      text-align: start;
    }
    td {
      padding: 0.5rem 0.75rem;
      border-top: 1px solid var(--line);
      overflow-wrap: anywhere;
    }
    tbody tr:hover {
      background: var(--surface);
    }
    tbody tr.chosen {
      background: var(--violet-wash);
    }
    .pick {
      width: 2.75rem;
      padding: 0;
      text-align: center;
    }
    .pick input {
      width: 1.25rem;
      height: 1.25rem;
      margin: 0.75rem;
      accent-color: var(--violet-bright);
    }
    .picture {
      width: 3.5rem;
      padding-inline: 0.25rem;
    }
    img,
    cv-disc {
      display: block;
      width: 3rem;
      height: 3rem;
    }
    img {
      border-radius: 8px;
      object-fit: cover;
    }
    .name a {
      display: block;
      color: inherit;
      font-weight: 650;
      text-decoration: none;
    }
    .name a:hover {
      text-decoration: underline;
    }
    .price {
      text-align: end;
      white-space: nowrap;
    }
    .state {
      display: inline-block;
      padding: 0.1rem 0.6rem;
      border-radius: 99px;
      background: var(--raised);
      font-size: 0.8125rem;
      font-weight: 600;
      white-space: nowrap;
    }
    .available_for_purchase {
      background: #12402a;
      color: #7df0ab;
    }
    .reserved {
      background: var(--bronze-wash);
      color: var(--bronze-bright);
    }
    .sold {
      background: var(--danger-wash);
      color: var(--danger);
    }
    @media (max-width: 52rem) {
      thead {
        display: none;
      }
      table,
      tbody {
        display: grid;
        gap: 0.6rem;
      }
      tr {
        display: flex;
        flex-wrap: wrap;
        align-items: center;
        gap: 0.35rem 0.9rem;
        padding: 0.8rem 0.9rem;
        border-radius: var(--radius);
        background: var(--surface);
      }
      td,
      .price {
        padding: 0;
        border: 0;
        text-align: start;
      }
      td:empty {
        display: none;
      }
      .name {
        flex: 1 1 calc(100% - 9rem);
        min-width: 0;
      }
      .pick {
        width: auto;
      }
      .pick input {
        display: block;
        margin: 0;
      }
    }
  `,
})
export class CymbalTable {
  readonly cymbals = input.required<CymbalSummary[]>();
  readonly selling = input.required<ReadonlyMap<string, Selling>>();
  /** Null while nobody knows. */
  readonly places = input.required<ReadonlyMap<string, Place> | null>();
  readonly chosen = model.required<ReadonlySet<string>>();

  protected readonly types = CYMBAL_TYPES;
  protected readonly grades = GRADES;
  protected readonly states = SELLING_STATES;
  protected readonly formatMoney = formatMoney;

  private readonly covers = httpResource<Cover[]>(() => {
    const ids = this.cymbals().map((cymbal) => cymbal.id);
    return ids.length ? `/api/media/covers?cymbalIds=${ids.join(',')}` : undefined;
  });
  /** While they load, or if they can't, the discs stay. */
  protected readonly photos = computed(
    () =>
      new Map(
        this.covers.hasValue() ? this.covers.value().map((c) => [c.cymbalId, c.thumbnail]) : [],
      ),
  );
  protected readonly allChosen = computed(
    () => !!this.cymbals().length && this.cymbals().every((each) => this.chosen().has(each.id)),
  );

  protected nameOf(cymbal: CymbalSummary): string {
    return `${cymbal.manufacturerName} ${cymbal.productLine} ${cymbal.modelName}`;
  }

  protected choose(id: string): void {
    const chosen = new Set(this.chosen());
    if (!chosen.delete(id)) {
      chosen.add(id);
    }
    this.chosen.set(chosen);
  }

  protected chooseAll(): void {
    const chosen = new Set(this.chosen());
    const all = this.allChosen();
    for (const { id } of this.cymbals()) {
      if (all) {
        chosen.delete(id);
      } else {
        chosen.add(id);
      }
    }
    this.chosen.set(chosen);
  }
}
