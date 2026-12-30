import { Component, ElementRef, inject } from '@angular/core';

/** When the tip reaches the metal, and when it leaves it again. */
export const CONTACT = 90;
const LEAVES = CONTACT + 30;
const SWING = 400;

/**
 * Its tip is where the host is. The hand is outside of the lower right corner, where the player
 * sits, so the stick turns around that end. Decorative, and only seen while it strikes.
 */
@Component({
  selector: 'cv-drumstick',
  template: `
    <svg viewBox="0 0 420 30" aria-hidden="true">
      <defs>
        <linearGradient id="stick-wood" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0" stop-color="#8d6a45" />
          <stop offset="0.24" stop-color="#e6cba2" />
          <stop offset="0.5" stop-color="#bf9565" />
          <stop offset="0.82" stop-color="#7a5433" />
          <stop offset="1" stop-color="#4a301d" />
        </linearGradient>
      </defs>
      <path
        d="M1 15C1 11.4 5 10 10 10C16 10 19 12.4 25 12.4C60 12 95 8.6 140 7.2L420 3V28L140 23.4
          C95 21.6 60 18 25 17.6C19 17.6 16 20 10 20C5 20 1 18.6 1 15Z"
        fill="url(#stick-wood)"
      />
      <path
        d="M60 14.4L420 9M110 16.8L400 17.4M170 12.6L330 11.4"
        fill="none"
        stroke="#5d3f26"
        stroke-opacity="0.22"
      />
    </svg>
  `,
  styles: `
    :host {
      position: absolute;
      width: 62%;
      margin-top: calc(-62% * 15 / 420);
      transform: rotate(37deg);
      transform-origin: 0 50%;
      pointer-events: none;
    }
    svg {
      display: block;
      width: 100%;
      opacity: 0;
      filter: drop-shadow(0.1rem 0.5rem 0.3rem rgb(0 0 0 / 40%));
      transform-origin: 100% 50%;
    }
  `,
})
export class Drumstick {
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  /** Down to the metal and back. It never goes through it. */
  strike(): Animation | undefined {
    const at = (milliseconds: number) => milliseconds / SWING;
    return this.host.nativeElement.querySelector('svg')!.animate?.(
      [
        { transform: 'rotate(13deg)', opacity: 0, easing: 'ease-in' },
        { transform: 'rotate(10deg)', opacity: 1, offset: at(0.3 * CONTACT), easing: 'ease-in' },
        { transform: 'rotate(0deg)', opacity: 1, offset: at(CONTACT) },
        { transform: 'rotate(0deg)', opacity: 1, offset: at(LEAVES), easing: 'ease-out' },
        { transform: 'rotate(8deg)', opacity: 1, offset: 0.7 },
        { transform: 'rotate(11deg)', opacity: 0 },
      ],
      { duration: SWING },
    );
  }
}
