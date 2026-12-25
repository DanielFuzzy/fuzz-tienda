import { Component, computed, inject, input, resource, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { QrApi } from './qr.api';
import { TranslatePipe } from '../../shared/i18n/i18n';

/** A sheet of labels at a real physical size. Reprinting gives the same codes again. */
@Component({
  selector: 'cv-print-page',
  imports: [TranslatePipe, RouterLink],
  template: `
    <div class="page-head">
      <h1>{{ 'Print labels' | t }}</h1>
      <div class="actions">
        <a class="button" routerLink="/qr">{{ 'Back to labels' | t }}</a>
        <button
          type="button"
          class="button primary"
          [disabled]="!labels.hasValue() || !labels.value().length"
          (click)="print()"
        >
          {{ 'Print' | t }}
        </button>
      </div>
    </div>
    <div class="settings">
      <div class="field">
        <label for="label-size">{{ 'Code size' | t }}</label>
        <select id="label-size" #choice (change)="size.set(+choice.value)">
          @for (option of sizes; track option) {
            <option [value]="option" [selected]="option === size()">{{ option }} mm</option>
          }
        </select>
      </div>
      <p class="muted">
        {{ 'Print at 100% scale. Test a label with your phone before sticking it on.' | t }}
      </p>
    </div>
    @if (labels.error(); as error) {
      <p class="notice error" role="alert">{{ describeError(error) }}</p>
    } @else if (labels.hasValue()) {
      <ul [style.--label-size]="size() + 'mm'">
        @for (label of labels.value(); track label.id) {
          <li>
            <img
              [src]="'/api/qr-labels/' + label.id + '/image.svg'"
              [alt]="'QR code {0}' | t: label.publicCode"
            />
            @if (label.cymbal; as cymbal) {
              <span>{{ cymbal.displayName }}</span>
            }
            <small>{{ label.publicCode }}</small>
          </li>
        } @empty {
          <li class="none">{{ 'Nothing to print. Choose labels on the QR labels page.' | t }}</li>
        }
      </ul>
    } @else {
      <p class="muted" role="status">{{ 'Loading…' | t }}</p>
    }
  `,
  styles: `
    .settings {
      display: flex;
      flex-wrap: wrap;
      align-items: end;
      gap: 0.5rem 1.25rem;
      margin-bottom: 1.5rem;
    }
    ul {
      display: flex;
      flex-wrap: wrap;
      gap: 4mm;
      margin: 0;
      padding: 0;
      list-style: none;
    }
    li {
      display: grid;
      width: calc(var(--label-size) + 4mm);
      padding: 2mm;
      border: 1px dashed var(--field-line);
      background: #fff;
      color: #000;
      font-size: 7pt;
      line-height: 1.2;
      text-align: center;
      overflow-wrap: anywhere;
      break-inside: avoid;
    }
    li.none {
      width: auto;
      border: 0;
      background: none;
      font-size: 1rem;
    }
    img {
      width: 100%;
    }
    small {
      font-size: 6pt;
    }
    @media print {
      .page-head,
      .settings {
        display: none;
      }
    }
  `,
})
export class PrintPage {
  private readonly api = inject(QrApi);

  /** Query parameter with label ids separated by commas. */
  readonly ids = input('');

  protected readonly describeError = describeError;
  protected readonly sizes = [15, 20, 25, 35, 50];
  protected readonly size = signal(25);
  private readonly list = computed(() => (this.ids() ?? '').split(',').filter(Boolean));
  protected readonly labels = resource({
    params: () => this.list(),
    loader: async ({ params }) => {
      const labels = await Promise.all(params.map((id) => this.api.label(id)));
      return labels.filter((label) => label.origin === 'GENERATED');
    },
  });

  protected print(): void {
    window.print();
  }
}
