import { Component, computed, input } from '@angular/core';
import { CymbalFormPage } from '../collection/cymbal-form-page';

/** Every cymbal of a batch gets a form of its own, so that nothing typed reaches the next one. */
@Component({
  selector: 'cv-sheet-page',
  imports: [CymbalFormPage],
  template: `
    @for (id of only(); track id) {
      <cv-cymbal-form-page [draft]="id" [batch]="batch()" />
    }
  `,
})
export class SheetPage {
  readonly batch = input.required<string>();
  readonly draft = input.required<string>();

  protected readonly only = computed(() => [this.draft()]);
}
