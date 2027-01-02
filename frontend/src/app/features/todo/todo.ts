import { httpResource } from '@angular/common/http';
import { Injectable, Signal, computed, linkedSignal, signal } from '@angular/core';
import { ImportView } from '../imports/imports.api';
import { ShopOffer } from '../offers/offers.api';
import { AdminOrders, turnsOf } from '../orders/orders.api';
import { WaitingPrice } from '../pricing/pricing.api';

/**
 * What waits for an admin: orders, offers, prices and imports. It follows from what the server knows, so
 * it disappears by itself once it is done. Only asked for while an admin's page is open.
 */
@Injectable({ providedIn: 'root' })
export class Todo {
  private readonly watching = signal(false);
  private readonly asked = signal(0);

  private readonly orders = this.ask<AdminOrders>('/api/orders');
  private readonly offers = this.ask<ShopOffer[]>('/api/offers?open=true');
  private readonly waitingPrices = this.ask<WaitingPrice[]>('/api/price-suggestions/waiting');

  private readonly openImports = this.ask<ImportView[]>('/api/imports?open=true');

  /** Bought in the United States and not registered yet. */
  readonly imports = computed(() => this.openImports()?.length ?? 0);
  /** Those of them where the next step is the owner's. */
  readonly toImport = computed(
    () => (this.openImports() ?? []).filter((each) => each.waitingFor === 'OWNER').length,
  );

  readonly toShip = computed(() => this.turns()?.toShip.length ?? 0);
  readonly toLookAt = computed(() => this.turns()?.toLookAt.length ?? 0);
  private readonly turns = computed(() => {
    const orders = this.orders();
    return orders && turnsOf(orders);
  });
  /** The ones that wait for the shop, not for the client. */
  private readonly unanswered = computed(() =>
    (this.offers() ?? []).filter((each) => each.state === 'PENDING'),
  );
  readonly toAnswer = computed(() => this.unanswered().length);
  /** When the first of these offers expires. */
  readonly answerBy = computed(
    () =>
      this.unanswered()
        .map((each) => each.expiresAt)
        .sort((a, b) => Date.parse(a) - Date.parse(b))[0] ?? null,
  );
  /** One without enough evidence has nothing to approve. */
  readonly toApprove = computed(
    () => (this.waitingPrices() ?? []).filter((each) => each.suggestion.price !== null).length,
  );

  /** On every page for admins. */
  look(): void {
    this.watching.set(true);
    this.reload();
  }

  /** Nobody is there to see it any more. */
  leave(): void {
    this.watching.set(false);
  }

  /** After something was done, or when somebody comes back to look. */
  reload(): void {
    this.asked.update((times) => times + 1);
  }

  /** Keeps the last answer while the next one is on its way, or if that fails. */
  private ask<T>(url: string): Signal<T | undefined> {
    const answer = httpResource<T>(() => {
      this.asked();
      return this.watching() ? url : undefined;
    });
    return linkedSignal<T | undefined | null, T | undefined>({
      // Null once nobody looks any more, so that the next person starts without it.
      source: () => (this.watching() ? (answer.hasValue() ? answer.value() : undefined) : null),
      computation: (now, before) => (now === null ? undefined : (now ?? before?.value)),
    });
  }
}
