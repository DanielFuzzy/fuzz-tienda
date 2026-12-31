import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';

export interface Me {
  email: string | null;
  name: string;
  emailVerified: boolean;
  password: boolean;
  google: boolean;
  role: 'client' | 'admin';
  owner: boolean;
  createdAt: string;
}

/** A person's own account. */
@Injectable({ providedIn: 'root' })
export class AccountApi {
  private readonly http = inject(HttpClient);

  me(): Promise<Me> {
    return firstValueFrom(this.http.get<Me>('/api/me'));
  }

  rename(name: string): Promise<unknown> {
    return firstValueFrom(this.http.put('/api/me/name', { name }));
  }

  /** Whether an email went out. */
  async sendConfirmation(): Promise<boolean> {
    return (await firstValueFrom(this.http.post<{ sent: boolean }>('/api/me/confirmation', null)))
      .sent;
  }

  confirm(token: string): Promise<unknown> {
    return firstValueFrom(this.http.post('/api/auth/confirm', { token }));
  }

  delete(): Promise<unknown> {
    return firstValueFrom(this.http.delete('/api/me'));
  }
}
