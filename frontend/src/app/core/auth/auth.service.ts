import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';

interface Session {
  authenticated: boolean;
  username: string | null;
}

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly session = signal<Session | null>(null);

  readonly username = () => this.session()?.username ?? null;

  /** Asks the server once per page load. The answer also delivers the CSRF cookie. */
  async isSignedIn(): Promise<boolean> {
    return (this.session() ?? (await this.refresh())).authenticated;
  }

  async signIn(username: string, password: string): Promise<void> {
    await this.refresh();
    await firstValueFrom(
      this.http.post('/api/auth/login', new HttpParams({ fromObject: { username, password } })),
    );
    await this.refresh();
  }

  async signOut(): Promise<void> {
    await firstValueFrom(this.http.post('/api/auth/logout', null));
    this.forget();
  }

  /** Drops the cached session, so the next check goes to the server. */
  forget(): void {
    this.session.set(null);
  }

  private async refresh(): Promise<Session> {
    const session = await firstValueFrom(this.http.get<Session>('/api/auth/session'));
    this.session.set(session);
    return session;
  }
}
