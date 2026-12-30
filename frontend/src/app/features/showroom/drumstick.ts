import { Component } from '@angular/core';

/** Lies on its side, with the tip at the left edge in the middle. Decorative. */
@Component({
  selector: 'cv-drumstick',
  template: `
    <svg viewBox="0 0 420 40" aria-hidden="true">
      <defs>
        <linearGradient id="stick-wood" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0" stop-color="#f6d29a" />
          <stop offset="0.34" stop-color="#c99152" />
          <stop offset="0.72" stop-color="#a76b35" />
          <stop offset="1" stop-color="#6e4528" />
        </linearGradient>
      </defs>
      <path
        d="M4 20 C4 14 10 12 18 12 C28 12 33 16 42 16 L160 10 L404 8 Q416 10 416 20 Q416 30 404 32
          L160 30 L42 24 C33 24 28 28 18 28 C10 28 4 26 4 20Z"
        fill="url(#stick-wood)"
        stroke="#684326"
        stroke-width="1.5"
      />
      <path d="M14 16 Q24 14 42 18 L400 12" fill="none" stroke="#fff0cf" stroke-opacity="0.6" />
    </svg>
  `,
  styles: `
    :host,
    svg {
      display: block;
      width: 100%;
    }
  `,
})
export class Drumstick {}
