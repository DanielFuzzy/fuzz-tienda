import { Component, input } from '@angular/core';
import { TranslatePipe } from '../../shared/i18n/i18n';

/**
 * Why the shop sent somebody here: they tapped the heart, the cart or the button for an offer. The
 * heart and the cart add what they tapped once they are signed in; an offer waits for them.
 */
@Component({
  selector: 'cv-sign-in-reason',
  imports: [TranslatePipe],
  template: `
    @switch (reason()) {
      @case ('favoritos') {
        <p class="notice" role="status">
          {{ 'Sign in or create an account to keep your favorite cymbals.' | t }}
        </p>
      }
      @case ('carrito') {
        <p class="notice" role="status">
          {{ 'Sign in or create an account to use your cart.' | t }}
        </p>
      }
      @case ('oferta') {
        <p class="notice" role="status">
          {{ 'Sign in or create an account to make an offer.' | t }}
        </p>
      }
    }
  `,
  styles: `
    p {
      margin: 0;
    }
  `,
})
export class SignInReason {
  /** The query parameter "para". Anything else shows nothing. */
  readonly reason = input<string | undefined>();
}
