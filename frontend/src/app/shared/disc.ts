import { Component, computed, input } from '@angular/core';

/**
 * A cymbal seen from above, drawn to scale: discs of the same CSS size show real relative
 * diameters. Decorative, because the diameter is always written next to it.
 */
@Component({
  selector: 'cv-disc',
  template: `
    <svg viewBox="-50 -50 100 100" aria-hidden="true">
      <circle r="49" class="reference" />
      <image
        href="/case/cymbal-face.webp"
        [attr.x]="-radius()"
        [attr.y]="-radius()"
        [attr.width]="2 * radius()"
        [attr.height]="2 * radius()"
      />
    </svg>
  `,
  styles: `
    :host {
      display: block;
      width: 5rem;
      flex: none;
    }
    svg {
      display: block;
      width: 100%;
    }
    .reference {
      fill: none;
      stroke: var(--line);
      stroke-width: 0.75;
      stroke-dasharray: 2 2.5;
    }
  `,
})
export class Disc {
  readonly inches = input.required<number>();

  /** The dashed reference ring is a 24-inch cymbal; anything larger fills it. */
  protected readonly radius = computed(() => (Math.min(this.inches(), 24) / 24) * 49);
}
