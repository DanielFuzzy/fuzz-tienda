import { Component, computed, input } from '@angular/core';

/** Draws the loudest value of each part. What is cut away is shown darker. */
@Component({
  selector: 'cv-waveform',
  template: `
    <svg
      [attr.viewBox]="'0 0 ' + peaks().length + ' 100'"
      preserveAspectRatio="none"
      aria-hidden="true"
    >
      <path [attr.d]="path()" />
      <rect x="0" y="0" height="100" [attr.width]="from() * peaks().length" />
      <rect
        y="0"
        height="100"
        [attr.x]="to() * peaks().length"
        [attr.width]="(1 - to()) * peaks().length"
      />
    </svg>
  `,
  styles: `
    svg {
      display: block;
      width: 100%;
      height: 4rem;
      border-radius: var(--radius);
      background: var(--vault);
    }
    path {
      fill: none;
      stroke: var(--violet-bright);
      stroke-width: 0.8;
    }
    rect {
      fill: var(--vault);
      fill-opacity: 0.72;
    }
  `,
})
export class Waveform {
  /** From 0 to 100. */
  readonly peaks = input.required<number[]>();
  /** What is used of it, as shares. */
  readonly from = input(0);
  readonly to = input(1);

  protected readonly path = computed(() =>
    this.peaks()
      .map((peak, i) => `M${i + 0.5} ${50 - Math.max(1, peak / 2)}V${50 + Math.max(1, peak / 2)}`)
      .join(''),
  );
}
