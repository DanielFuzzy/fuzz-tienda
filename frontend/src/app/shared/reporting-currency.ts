import { HttpClient } from '@angular/common/http';
import { Injectable, effect, inject, signal, untracked } from '@angular/core';
import { firstValueFrom } from 'rxjs';

/** The currency in which the owner wants to see amounts. The server keeps it. */
@Injectable({ providedIn: 'root' })
export class ReportingCurrency {
  private readonly http = inject(HttpClient);
  private readonly count = signal(0);
  /** Goes up with every choice. */
  readonly changes = this.count.asReadonly();

  async choose(currency: string): Promise<void> {
    await firstValueFrom(this.http.put('/api/currencies/reporting', { currency }));
    this.count.update((before) => before + 1);
  }
}

/** Asks again for what depends on the currency. Until the answer is there, the old one stays. */
export function reloadWithCurrency(reload: () => void): void {
  const { changes } = inject(ReportingCurrency);
  let seen = untracked(changes);
  effect(() => {
    if (changes() !== seen) {
      seen = changes();
      untracked(reload);
    }
  });
}
