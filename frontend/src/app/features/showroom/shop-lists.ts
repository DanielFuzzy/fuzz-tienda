import { HttpClient } from '@angular/common/http';
import { Injectable, computed, effect, inject, signal, untracked } from '@angular/core';
import { Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';

/** The two lists that every account has in the shop. */
export type ShopListName = 'favorites' | 'cart';

/** What the server keeps: only which cymbal, and since when. */
export interface ShopEntry {
  cymbalId: string;
  addedAt: string;
}

/** Why a visitor is sent to sign in. It is shown there, in the address. */
export const REASONS = { favorites: 'favoritos', cart: 'carrito' } as const;
export type Reason = (typeof REASONS)[ShopListName];

const PENDING = 'cymbal-vault.shop-list-pending';

/**
 * A person's favorites and cart. Visitors have neither: a tap takes them to sign in, and what they
 * tapped is added once they are back. Nothing is kept in the browser beyond that one tap.
 */
@Injectable({ providedIn: 'root' })
export class ShopLists {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  private readonly lists = signal<Record<ShopListName, readonly string[]>>({
    favorites: [],
    cart: [],
  });
  /** Null while it isn't known yet. */
  readonly signedIn = signal<boolean | null>(null);
  readonly favorites = computed(() => new Set(this.lists().favorites));
  /** Newest first. */
  readonly cart = computed(() => this.lists().cart);
  readonly inCart = computed(() => new Set(this.lists().cart));
  /** What is being changed right now, so that a button can wait. */
  readonly busy = signal<ReadonlySet<string>>(new Set());
  readonly error = signal(false);

  private loading: Promise<void> | null = null;
  /** Answers that arrive for somebody who has signed out since are dropped. */
  private generation = 0;
  /** Whose lists these are: undefined until the session is known, null for a visitor. */
  private owner: string | null | undefined = undefined;

  constructor() {
    // Signing in or out elsewhere on the page shows the lists of whoever is there now.
    effect(() => {
      const who = this.auth.username();
      untracked(() => {
        // Nothing changed, or a load that is still asking for the session will see it anyway.
        if (who === this.owner || (this.owner === undefined && this.loading)) {
          return;
        }
        this.generation++;
        this.loading = null;
        this.lists.set({ favorites: [], cart: [] });
        this.signedIn.set(null);
        void this.load();
      });
    });
  }

  /** Once per person and page load. */
  load(): Promise<void> {
    this.loading ??= this.fetch();
    return this.loading;
  }

  /** Asks again, once something else has changed the lists. */
  refresh(): Promise<void> {
    this.loading = null;
    return this.load();
  }

  has(list: ShopListName, cymbalId: string): boolean {
    return this.lists()[list].includes(cymbalId);
  }

  isBusy(list: ShopListName, cymbalId: string): boolean {
    return this.busy().has(`${list}:${cymbalId}`);
  }

  async toggle(list: ShopListName, cymbalId: string): Promise<void> {
    await (this.has(list, cymbalId) ? this.remove(list, cymbalId) : this.add(list, cymbalId));
  }

  async add(list: ShopListName, cymbalId: string): Promise<void> {
    // Once it is known, the heart fills at the tap itself.
    if (this.signedIn() === null) {
      await this.load();
    }
    if (!this.signedIn()) {
      remember({ list, cymbalId });
      await this.router.navigate(['/login'], {
        queryParams: { returnTo: this.router.url, para: REASONS[list] },
      });
      return;
    }
    await this.change(list, cymbalId, true);
  }

  async remove(list: ShopListName, cymbalId: string): Promise<void> {
    await this.change(list, cymbalId, false);
  }

  private async change(list: ShopListName, cymbalId: string, add: boolean): Promise<void> {
    const key = `${list}:${cymbalId}`;
    if (this.busy().has(key)) {
      return;
    }
    this.busy.update((now) => new Set(now).add(key));
    this.error.set(false);
    const before = this.lists();
    // Shown at once; put back if the server says no.
    this.lists.set({
      ...before,
      [list]: add
        ? [cymbalId, ...before[list].filter((each) => each !== cymbalId)]
        : before[list].filter((each) => each !== cymbalId),
    });
    try {
      const address = `/api/me/${list}/${cymbalId}`;
      await firstValueFrom(add ? this.http.put(address, null) : this.http.delete(address));
    } catch {
      this.lists.update((now) => ({ ...now, [list]: before[list] }));
      this.error.set(true);
    } finally {
      this.busy.update((now) => {
        const next = new Set(now);
        next.delete(key);
        return next;
      });
    }
  }

  private async fetch(): Promise<void> {
    const generation = this.generation;
    const session = await this.auth.current().catch(() => null);
    if (generation !== this.generation) {
      return;
    }
    this.owner = session?.username ?? null;
    if (!session?.authenticated) {
      this.signedIn.set(false);
      return;
    }
    try {
      const [favorites, cart] = await Promise.all(
        (['favorites', 'cart'] as const).map((list) =>
          firstValueFrom(this.http.get<ShopEntry[]>(`/api/me/${list}`)),
        ),
      );
      if (generation !== this.generation) {
        return;
      }
      this.lists.set({
        favorites: favorites.map((each) => each.cymbalId),
        cart: cart.map((each) => each.cymbalId),
      });
      this.signedIn.set(true);
    } catch {
      this.signedIn.set(true);
      this.error.set(true);
      return;
    }
    const pending = recalled();
    if (pending) {
      await this.change(pending.list, pending.cymbalId, true);
    }
  }
}

interface Pending {
  list: ShopListName;
  cymbalId: string;
}

function remember(pending: Pending): void {
  try {
    sessionStorage.setItem(PENDING, JSON.stringify(pending));
  } catch {
    // Then they tap once more after signing in.
  }
}

/** Only once, and only something that makes sense. */
function recalled(): Pending | null {
  try {
    const stored = sessionStorage.getItem(PENDING);
    sessionStorage.removeItem(PENDING);
    const pending = stored ? (JSON.parse(stored) as Partial<Pending>) : null;
    return pending &&
      (pending.list === 'favorites' || pending.list === 'cart') &&
      typeof pending.cymbalId === 'string' &&
      /^[0-9a-f-]{36}$/i.test(pending.cymbalId)
      ? { list: pending.list, cymbalId: pending.cymbalId }
      : null;
  } catch {
    return null;
  }
}
