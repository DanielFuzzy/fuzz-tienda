import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { GoogleButton } from './google-button';

describe("Google's button", () => {
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
  });

  it('shows nothing while Google is not set up, and loads none of its code', async () => {
    const fixture = TestBed.createComponent(GoogleButton);
    TestBed.inject(HttpTestingController)
      .expectOne('/api/auth/providers')
      .flush({ google: false, googleClientId: null });
    await fixture.whenStable();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent.trim()).toBe('');
    expect(document.querySelector('script[src*="accounts.google.com"]')).toBeNull();
  });

  it('is drawn by Google, never wider than Google allows', async () => {
    const renderButton = vi.fn();
    vi.stubGlobal('google', { accounts: { id: { initialize: vi.fn(), renderButton } } });
    const width = vi.spyOn(HTMLElement.prototype, 'clientWidth', 'get').mockReturnValue(900);
    try {
      const fixture = TestBed.createComponent(GoogleButton);
      TestBed.inject(HttpTestingController)
        .expectOne('/api/auth/providers')
        .flush({ google: true, googleClientId: 'shop.apps.googleusercontent.com' });
      await vi.waitFor(() => {
        fixture.detectChanges();
        expect(renderButton).toHaveBeenCalledOnce();
      });
      expect(renderButton.mock.lastCall![1]).toMatchObject({ width: 400, text: 'continue_with' });
    } finally {
      width.mockRestore();
      vi.unstubAllGlobals();
    }
  });
});
