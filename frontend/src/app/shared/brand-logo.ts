import { Component, booleanAttribute, input } from '@angular/core';

/** The name of the shop, as in the logo. */
export const SHOP_NAME = 'Fuzz Tienda';

/** The logo in its own colours, as a transparent PNG that floats on the page with no box behind it. */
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
