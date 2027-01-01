import { Typed } from '../../shared/unsaved';
import { Component, computed, inject, input, output, signal, viewChild } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { describeError } from '../../core/api/problem';
import { LocalDatePipe, TranslatePipe } from '../../shared/i18n/i18n';
import {
  DeliveriesApi,
  OpenDelivery,
  describeWait,
  isLate,
  today,
  trackingPage,
} from './deliveries.api';
import { DeliveryFields } from './delivery-fields';

/** One purchase on its way, and the button for the moment it is here. */
@Component({
  selector: 'cv-delivery-card',
  imports: [Typed, DeliveryFields, LocalDatePipe, RouterLink, TranslatePipe],
  template: `
    @let item = open();
    @let delivery = item.delivery;
    <section class="panel" [class.late]="late()" [attr.aria-label]="'On its way' | t">
      @if (named()) {
        <h2>
          <a [routerLink]="['/cymbals', item.cymbal.id]">{{ item.cymbal.displayName }}</a>
        </h2>
      }
      <p class="state">
        <strong>{{ wait() }}</strong>
        <span class="muted">
          {{ (delivery.status === 'SHIPPED' ? 'Sent by the seller' : 'Not sent yet') | t }}
          @if (delivery.expectedBy) {
            ·
            {{
              delivery.expectedFrom
                ? ('{0} to {1}'
                  | t
                    : (delivery.expectedFrom | date: 'mediumDate')
                    : (delivery.expectedBy | date: 'mediumDate'))
                : (delivery.expectedBy | date: 'mediumDate')
            }}
          }
        </span>
      </p>
      @if (delivery.carrier || delivery.trackingNumber) {
        <p class="parcel">
          {{ delivery.carrier }}
          @if (page(); as address) {
            <a [href]="address" target="_blank" rel="noopener noreferrer">{{
              delivery.trackingNumber
            }}</a>
          } @else {
            {{ delivery.trackingNumber }}
          }
        </p>
      }
      @if (error(); as message) {
        <p class="notice error" role="alert">{{ message }}</p>
      }
      @if (editing()) {
        <form cvTyped (submit)="$event.preventDefault(); save()">
          <cv-delivery-fields [suggestion]="values()" />
          <div class="actions">
            <button class="button primary" [disabled]="busy()">{{ 'Save' | t }}</button>
            <button type="button" class="button" (click)="editing.set(false)">
              {{ 'Cancel' | t }}
            </button>
            <button type="button" class="text-button" [disabled]="busy()" (click)="unfollow()">
              {{ 'It was never on its way' | t }}
            </button>
          </div>
        </form>
      } @else {
        <div class="actions">
          <button type="button" class="button primary" [disabled]="busy()" (click)="arrived()">
            {{ 'It has arrived' | t }}
          </button>
          <button type="button" class="button" (click)="editing.set(true)">
            {{ 'Change the delivery' | t }}
          </button>
        </div>
      }
    </section>
  `,
  styles: `
    .panel {
      border-left: 4px solid var(--bronze);
      overflow-wrap: anywhere;
    }
    .late {
      border-left-color: var(--danger);
    }
    h2 {
      margin: 0 0 0.35rem;
      font-size: 1.1rem;
    }
    p {
      margin: 0 0 0.5rem;
    }
    .state strong {
      display: block;
      font-size: 1.15rem;
    }
  `,
})
export class DeliveryCard {
  private readonly api = inject(DeliveriesApi);
  private readonly router = inject(Router);

  readonly open = input.required<OpenDelivery>();
  /** Whether to say which cymbal it is. */
  readonly named = input(false);
  readonly changed = output<void>();

  protected readonly editing = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  private readonly fields = viewChild(DeliveryFields);

  protected readonly wait = () => describeWait(this.open().delivery);
  protected readonly late = () => isLate(this.open().delivery);
  protected readonly page = computed(() => trackingPage(this.open().delivery));
  protected readonly values = computed(() => {
    const { status, expectedFrom, expectedBy, carrier, trackingNumber } = this.open().delivery;
    return { shipped: status !== 'ORDERED', expectedFrom, expectedBy, carrier, trackingNumber };
  });

  protected async save(): Promise<void> {
    const input = this.fields()!.read();
    if (input && (await this.run(() => this.api.follow(this.open().acquisitionId, input)))) {
      this.editing.set(false);
      this.changed.emit();
    }
  }

  protected async unfollow(): Promise<void> {
    if (await this.run(() => this.api.unfollow(this.open().acquisitionId))) {
      this.changed.emit();
    }
  }

  protected async arrived(): Promise<void> {
    if (await this.run(() => this.api.arrived(this.open().acquisitionId, today()))) {
      await this.router.navigate(['/cymbals', this.open().cymbal.id, 'arrived']);
    }
  }

  private async run(action: () => Promise<unknown>): Promise<boolean> {
    this.busy.set(true);
    this.error.set(null);
    try {
      await action();
      return true;
    } catch (error) {
      this.error.set(describeError(error));
      return false;
    } finally {
      this.busy.set(false);
    }
  }
}
