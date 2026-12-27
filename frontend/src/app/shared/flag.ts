import { Component, input } from '@angular/core';

/** A small flag. What it stands for is said by the button around it. */
@Component({
  selector: 'cv-flag',
  template: `
    @switch (of()) {
      @case ('us') {
        <svg viewBox="0 0 19 13" aria-hidden="true">
          <path fill="#fff" d="M0 0h19v13H0z" />
          <path
            stroke="#b22234"
            d="M0 .5h19M0 2.5h19M0 4.5h19M0 6.5h19M0 8.5h19M0 10.5h19M0 12.5h19"
          />
          <path fill="#3c3b6e" d="M0 0h8.5v7H0z" />
          <path
            stroke="#fff"
            stroke-width=".8"
            stroke-dasharray=".8 1.1"
            d="M1 1.4h7M2 2.8h6M1 4.2h7M2 5.6h6"
          />
        </svg>
      }
      @case ('mx') {
        <svg viewBox="0 0 19 13" aria-hidden="true">
          <path fill="#fff" d="M0 0h19v13H0z" />
          <path fill="#006847" d="M0 0h6.33v13H0z" />
          <path fill="#ce1126" d="M12.67 0H19v13h-6.33z" />
          <!-- The eagle, as far as it can be seen in this size. -->
          <path
            fill="#8a5a2b"
            d="M8 5.1c.5-1.2 1.5-1.6 2.5-1.2l.7.5-.6.3c.5.7.5 1.6-.1 2.2l-1 .7-1.3-.4c-.6-.6-.6-1.4-.2-2.1z"
          />
          <path
            fill="none"
            stroke="#4d8b31"
            stroke-width=".7"
            stroke-linecap="round"
            d="M7.3 7.2c.3 1.5 1.1 2.2 2.2 2.2s1.900-.7 2.200-2.200"
          />
        </svg>
      }
    }
  `,
  styles: `
    :host {
      display: block;
    }
    svg {
      display: block;
      width: 1.4rem;
      border-radius: 2px;
    }
  `,
})
export class Flag {
  readonly of = input.required<'us' | 'mx'>();
}
