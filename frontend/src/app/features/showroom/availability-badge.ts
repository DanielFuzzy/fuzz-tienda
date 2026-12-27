import { Component, input } from '@angular/core';
import { AVAILABILITIES, Availability } from './showroom.api';

@Component({
  selector: 'cv-availability-badge',
  template: `<span [class]="availability().toLowerCase()">{{ names[availability()] }}</span>`,
  styles: `
    span {
      display: inline-block;
      padding: 0.2rem 0.7rem;
      border-radius: 99px;
      background: var(--raised);
      font-size: 0.8125rem;
      font-weight: 650;
    }
    .available_for_purchase {
      background: #12402a;
      color: #7df0ab;
    }
    .sold {
      background: var(--danger-wash);
      color: var(--danger);
    }
    .reserved {
      background: var(--bronze-wash);
      color: var(--bronze-bright);
    }
  `,
})
export class AvailabilityBadge {
  readonly availability = input.required<Availability>();
  protected readonly names = AVAILABILITIES;
}
