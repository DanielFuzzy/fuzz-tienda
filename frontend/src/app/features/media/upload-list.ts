import { Component, input, output } from '@angular/core';
import { Upload } from './upload-queue';
import { TranslatePipe } from '../../shared/i18n/i18n';

@Component({
  selector: 'cv-upload-list',
  imports: [TranslatePipe],
  template: `
    <ul>
      @for (upload of uploads(); track upload.file) {
        <li>
          <span class="name">{{ upload.file.name }}</span>
          @if (upload.error) {
            <span class="problem" role="alert">{{ upload.error }}</span>
            <button type="button" class="text-button" (click)="again.emit(upload)">
              {{ 'Try again' | t }}
            </button>
            <button type="button" class="text-button" (click)="dismissed.emit(upload)">
              {{ 'Dismiss' | t }}
            </button>
          } @else {
            <progress
              max="100"
              [value]="upload.percent"
              [attr.aria-label]="'Uploading {0}' | t: upload.file.name"
            ></progress>
          }
        </li>
      }
    </ul>
  `,
  styles: `
    ul {
      margin: 1rem 0 0;
      padding: 0;
      list-style: none;
    }
    li {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 0.25rem 1rem;
      min-height: 2.75rem;
    }
    .name {
      flex: 1 1 10rem;
      overflow-wrap: anywhere;
    }
    progress {
      flex: 1 1 10rem;
      height: 0.6rem;
      accent-color: var(--bronze);
    }
    .problem {
      color: var(--danger);
    }
  `,
})
export class UploadList {
  readonly uploads = input.required<Upload[]>();
  readonly again = output<Upload>();
  readonly dismissed = output<Upload>();
}
