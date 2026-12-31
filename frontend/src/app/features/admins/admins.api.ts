import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';

export interface Admin {
  email: string | null;
  name: string;
  owner: boolean;
  lastSignInAt: string | null;
}

/** Admin rights for an email that has no confirmed account yet. */
export interface WaitingGrant {
  email: string;
  grantedBy: string;
  grantedAt: string;
}

export interface Admins {
  admins: Admin[];
  waiting: WaitingGrant[];
}

export type GrantState = 'ADMIN' | 'WAITING';

/** Only for the owner. */
@Injectable({ providedIn: 'root' })
export class AdminsApi {
  private readonly http = inject(HttpClient);

  async grant(email: string): Promise<GrantState> {
    return (
      await firstValueFrom(
        this.http.post<{ email: string; state: GrantState }>('/api/admins', { email }),
      )
    ).state;
  }

  revoke(email: string): Promise<unknown> {
    return firstValueFrom(this.http.delete(`/api/admins/${encodeURIComponent(email)}`));
  }
}
