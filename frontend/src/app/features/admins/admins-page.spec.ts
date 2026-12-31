import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { AdminsPage } from './admins-page';

describe('the admins page', () => {
  it('lists the admins, keeps the owner, and says when a grant waits', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AdminsPage);
    const page: HTMLElement = fixture.nativeElement;
    fixture.detectChanges();
    await vi.waitFor(() =>
      http.expectOne('/api/admins').flush({
        admins: [
          { email: 'owner@example.com', name: 'Daniel', owner: true, lastSignInAt: null },
          { email: 'ana@example.com', name: 'Ana', owner: false, lastSignInAt: null },
        ],
        waiting: [],
      }),
    );
    await fixture.whenStable();
    fixture.detectChanges();
    const rows = [...page.querySelectorAll('.people li')];
    expect(rows).toHaveLength(2);
    expect(rows[0].querySelector('button')).toBeNull();
    expect(rows[1].querySelector('button')?.textContent.trim()).toBe('Remove');

    const input = page.querySelector<HTMLInputElement>('#email')!;
    input.value = 'Luis@Example.com';
    input.dispatchEvent(new Event('input'));
    page.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));
    const grant = http.expectOne('/api/admins');
    expect(grant.request.body).toEqual({ email: 'luis@example.com' });
    grant.flush({ email: 'luis@example.com', state: 'WAITING' });
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(page.querySelector('[role=status]')?.textContent).toContain(
        'luis@example.com becomes an admin once they sign in with Google or confirm this email.',
      );
    });
  });
});
