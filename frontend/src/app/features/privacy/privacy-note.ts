import { Component, computed, inject, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TranslatePipe, language } from '../../shared/i18n/i18n';
import { shortText } from './notice-text';
import { Privacy } from './privacy';

/** The short privacy notice, where data is asked for. Nothing until the notice is published. */
@Component({
  selector: 'cv-privacy-note',
  imports: [RouterLink, TranslatePipe],
  template: `
    @if (text(); as paragraphs) {
      <details [open]="open()">
        <summary>{{ 'How we use your data' | t }}</summary>
        @for (paragraph of paragraphs; track $index) {
          <p>{{ paragraph }}</p>
        }
        <p>
          <a routerLink="/privacidad" target="_blank">{{ 'Read the whole privacy notice' | t }}</a>
        </p>
      </details>
    }
  `,
  styles: `
    details {
      font-size: 0.875rem;
      line-height: 1.5;
      color: var(--ink-muted);
      overflow-wrap: anywhere;
    }
    summary {
      cursor: pointer;
    }
    p {
      margin: 0.5rem 0 0;
    }
  `,
})
export class PrivacyNote {
  readonly open = input(false);

  private readonly privacy = inject(Privacy);
  protected readonly text = computed(() => {
    const who = this.privacy.responsible();
    return who && shortText(language(), who);
  });
}
