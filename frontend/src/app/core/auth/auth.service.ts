import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { language } from '../../shared/i18n/i18n';

export interface Session {
  authenticated: boolean;
  /** What the server records as the author of a change. */
  username: string | null;
  name: string | null;
  email: string | null;
  role: 'client' | 'admin' | null;
  owner: boolean;
  emailVerified: boolean;
}

export interface Providers {
  google: boolean;
  googleClientId: string | null;
}

export interface NewAccount {
  email: string;
  password: string;
  name: string;
}

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly session = signal<Session | null>(null);
  private providers: Promise<Providers> | null = null;

  readonly username = () => this.session()?.username ?? null;
  readonly name = () => this.session()?.name ?? null;
  /** Only once the session is known. */
  readonly admin = () => this.session()?.role === 'admin';
  readonly owner = () => this.session()?.owner === true;

  /** Asks the server once per page load. The answer also delivers the CSRF cookie. */
  async isSignedIn(): Promise<boolean> {
    return (await this.current()).authenticated;
  }

  async isAdmin(): Promise<boolean> {
    return (await this.current()).role === 'admin';
  }

  async isOwner(): Promise<boolean> {
    return (await this.current()).owner;
  }

  async current(): Promise<Session> {
    return this.session() ?? (await this.refresh());
  }

  /** With an email, or the owner's username, and a password. */
  async signIn(login: string, password: string): Promise<void> {
    await this.refresh();
    await firstValueFrom(
      this.http.post(
        '/api/auth/login',
        new HttpParams({ fromObject: { username: login, password } }),
      ),
    );
    await this.refresh();
  }

  async signUp(account: NewAccount): Promise<void> {
    await this.refresh();
    await firstValueFrom(this.http.post('/api/auth/signup', { ...account, language: language() }));
    await this.refresh();
  }

  /** With the ID token that Google's button handed over. */
  async signInWithGoogle(credential: string): Promise<void> {
    await this.refresh();
    await firstValueFrom(this.http.post('/api/auth/google', { credential, language: language() }));
    await this.refresh();
  }

  /** Whether signing in with Google is set up. Asked once. */
  ways(): Promise<Providers> {
    this.providers ??= firstValueFrom(this.http.get<Providers>('/api/auth/providers')).catch(
      () => ({ google: false, googleClientId: null }),
    );
    return this.providers;
  }

  async signOut(): Promise<void> {
    await firstValueFrom(this.http.post('/api/auth/logout', null));
    this.forget();
  }

  /** Drops the cached session, so the next check goes to the server. */
  forget(): void {
    this.session.set(null);
  }

  async refresh(): Promise<Session> {
    const session = await firstValueFrom(this.http.get<Session>('/api/auth/session'));
    this.session.set(session);
    return session;
  }
}
