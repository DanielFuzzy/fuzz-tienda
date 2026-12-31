import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { ForgotPasswordPage } from './forgot-password-page';
import { ResetPasswordPage } from './reset-password-page';

const session = (authenticated: boolean) => ({
  authenticated,
  username: authenticated ? 'ana@example.com' : null,
  name: authenticated ? 'Ana' : null,
  email: authenticated ? 'ana@example.com' : null,
  role: authenticated ? 'client' : null,
  owner: false,
  emailVerified: authenticated,
});

describe('a forgotten password', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter(
          [
            { path: 'cuenta/olvide-mi-contrasena', component: ForgotPasswordPage },
            { path: 'cuenta/nueva-contrasena', component: ResetPasswordPage },
            { path: 'cuenta', children: [] },
            { path: 'login', children: [] },
            { path: 'catalogo', children: [] },
          ],
          withComponentInputBinding(),
        ),
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  const type = (page: HTMLElement, id: string, value: string) => {
    const input = page.querySelector<HTMLInputElement>(`#${id}`)!;
    input.value = value;
    input.dispatchEvent(new Event('input'));
  };

  it('asks for a link and says the same whatever the answer', async () => {
    const harness = await RouterTestingHarness.create('/cuenta/olvide-mi-contrasena');
    const page = harness.routeNativeElement!;
    type(page, 'email', 'ana@example.com');
    page.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));
    await vi.waitFor(() => http.expectOne('/api/auth/session').flush(session(false)));
    await vi.waitFor(() => {
      const ask = http.expectOne('/api/auth/password/forgot');
      expect(ask.request.body).toEqual({ email: 'ana@example.com' });
      ask.flush({ emailsOn: true });
    });
    await vi.waitFor(() => {
      harness.detectChanges();
      expect(page.querySelector('[role=status]')?.textContent).toContain(
        'If an account has this email, a link to choose a new password is on its way.',
      );
    });
    expect(page.querySelector('#email')).toBeNull();
  });

  it('says so when emails do not go out', async () => {
    const harness = await RouterTestingHarness.create('/cuenta/olvide-mi-contrasena');
    const page = harness.routeNativeElement!;
    type(page, 'email', 'ana@example.com');
    page.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));
    await vi.waitFor(() => http.expectOne('/api/auth/session').flush(session(false)));
    await vi.waitFor(() => http.expectOne('/api/auth/password/forgot').flush({ emailsOn: false }));
    await vi.waitFor(() => {
      harness.detectChanges();
      expect(page.querySelector('[role=alert]')?.textContent).toContain(
        "Emails can't be sent right now.",
      );
    });
  });

  it('sets the new password with the token, signs in and goes to the account', async () => {
    const harness = await RouterTestingHarness.create('/cuenta/nueva-contrasena?token=abc');
    const page = harness.routeNativeElement!;
    type(page, 'password', 'a long new secret');
    type(page, 'again', 'a long new secrex');
    page.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));
    harness.detectChanges();
    expect(page.querySelector('[role=alert]')?.textContent).toContain(
      'The two passwords are not the same.',
    );
    http.expectNone('/api/auth/password/reset');

    type(page, 'again', 'a long new secret');
    page.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));
    await vi.waitFor(() => http.expectOne('/api/auth/session').flush(session(false)));
    await vi.waitFor(() => {
      const reset = http.expectOne('/api/auth/password/reset');
      expect(reset.request.body).toEqual({ token: 'abc', password: 'a long new secret' });
      reset.flush(null, { status: 204, statusText: 'No Content' });
    });
    await vi.waitFor(() => http.expectOne('/api/auth/session').flush(session(true)));
    await vi.waitFor(() => expect(TestBed.inject(Router).url).toBe('/cuenta'));
  });
});
