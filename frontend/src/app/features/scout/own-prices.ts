import { HttpClient } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { labels } from '../../shared/i18n/i18n';

export const LIKENESS = labels({
  SAME_MODEL: 'Same model',
  SAME_LINE: 'Same line',
  SAME_MAKER: 'Same maker',
  SAME_KIND: 'Same type and size',
});

/** What the owner says a find would sell for, in pesos. */
export interface OwnPrice {
  id: string;
  price: number;
  currency: string;
  setAt: string;
}

/** Something like a find that the owner sold, or only set a price for. */
export interface Similar {
  title: string;
  price: number;
  currency: string;
  day: string;
  grade: string | null;
  likeness: keyof typeof LIKENESS;
  sold: boolean;
}

export interface NamedCymbal {
  manufacturer: string | null;
  productLine: string | null;
  modelName: string | null;
  type: string | null;
  diameterInches: number | null;
}

/** The owner's prices of all finds, read once, since a page shows many finds. */
@Injectable({ providedIn: 'root' })
export class OwnPrices {
  private readonly http = inject(HttpClient);
  private readonly prices = signal<Readonly<Record<string, OwnPrice>>>({});

  constructor() {
    void this.load();
  }

  of(id: string): OwnPrice | null {
    return this.prices()[id] ?? null;
  }

  similar(id: string, cymbal: NamedCymbal): Promise<Similar[]> {
    const known = Object.entries(cymbal).filter(([, value]) => value !== null);
    return firstValueFrom(
      this.http.get<Similar[]>(`/api/own-prices/${id}/similar`, {
        params: Object.fromEntries(known),
      }),
    );
  }

  async set(id: string, price: number, cymbal: NamedCymbal): Promise<void> {
    const own = await firstValueFrom(
      this.http.put<OwnPrice>(`/api/own-prices/${id}`, { price, cymbal }),
    );
    this.prices.update((all) => ({ ...all, [id]: own }));
  }

  async remove(id: string): Promise<void> {
    await firstValueFrom(this.http.delete(`/api/own-prices/${id}`));
    this.prices.update((all) =>
      Object.fromEntries(Object.entries(all).filter(([each]) => each !== id)),
    );
  }

  private async load(): Promise<void> {
    try {
      const all = await firstValueFrom(this.http.get<OwnPrice[]>('/api/own-prices'));
      this.prices.update((newer) => ({
        ...Object.fromEntries(all.map((own) => [own.id, own])),
        ...newer,
      }));
    } catch {
      // The finds are still useful without them.
    }
  }
}
