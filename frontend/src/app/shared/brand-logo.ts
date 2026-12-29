import { Component, booleanAttribute, input } from '@angular/core';

/** The name of the shop, as in the logo. */
export const SHOP_NAME = 'Fuzz Tienda';

/**
 * The logo in its own colours, as a transparent PNG. Its darkest strokes get lost on the dark page,
 * so it sits on a small pale lavender plate taken from the logo's own violets and the page's ink.
 */
@Component({
  selector: 'cv-brand-logo',
  template: `
    <picture>
      @if (compact()) {
        <source media="(max-width: 40rem)" srcset="fuzz.png" width="844" height="381" />
      }
      <img src="fuzz-tienda.png" [alt]="name" width="1867" height="381" />
    </picture>
  `,
  styles: `
    :host {
      display: inline-block;
      padding: 0.32em 0.6em;
      border: 1px solid color-mix(in srgb, var(--violet-bright) 45%, transparent);
      border-radius: 0.6em;
      background: linear-gradient(105deg, var(--on-vault) 0%, #ddd6f5 100%);
      box-shadow:
        inset 0 1px 0 rgb(255 255 255 / 0.7),
        0 2px 8px rgb(0 0 0 / 0.35);
    }
    img {
      display: block;
      width: auto;
      height: 1.75em;
    }
  `,
})
export class BrandLogo {
  protected readonly name = SHOP_NAME;

  /** On phones, only the word "Fuzz". */
  readonly compact = input(false, { transform: booleanAttribute });
}
