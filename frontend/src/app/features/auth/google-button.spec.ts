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
});
