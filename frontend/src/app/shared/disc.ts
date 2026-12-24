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
      <circle [attr.r]="radius()" class="bow" />
      @for (groove of grooves(); track groove) {
        <circle [attr.r]="groove" class="groove" />
      }
      <circle [attr.r]="radius() * 0.24" class="bell" />
      <circle r="1.6" class="hole" />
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
    .bow {
      fill: var(--bronze-bright);
    }
    .groove {
      fill: none;
      stroke: var(--bronze);
      stroke-width: 0.5;
      opacity: 0.55;
    }
    .bell {
      fill: #e9b85f;
      stroke: var(--bronze);
      stroke-width: 0.6;
    }
    .hole {
      fill: var(--vault);
    }
  `,
})
export class Disc {
  readonly inches = input.required<number>();

  /** The dashed reference ring is a 24-inch cymbal; anything larger fills it. */
  protected readonly radius = computed(() => (Math.min(this.inches(), 24) / 24) * 49);
  protected readonly grooves = computed(() =>
    [0.36, 0.48, 0.6, 0.72, 0.84, 0.94].map((share) => share * this.radius()),
  );
}
