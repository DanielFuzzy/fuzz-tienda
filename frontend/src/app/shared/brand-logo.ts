import { Component, booleanAttribute, input } from '@angular/core';

/** The name of the shop, as in the logo. */
export const SHOP_NAME = 'Fuzz Tienda';

/** The logo in its own colours. They are too dark for the page, so it sits on white, as on the shop's photos. */
@Component({
  selector: 'cv-brand-logo',
  template: `
    <picture>
      @if (compact()) {
        <source media="(max-width: 40rem)" srcset="fuzz.svg" width="844" height="381" />
      }
      <img src="fuzz-tienda.svg" [alt]="name" width="1867" height="381" />
    </picture>
  `,
  styles: `
    :host {
      display: inline-block;
      padding: 0.55em 0.8em;
      border-radius: var(--radius);
      background: #fff;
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
