import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { CodePage } from './code-page';

describe('CodePage', () => {
  function open(label: object) {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    const fixture = TestBed.createComponent(CodePage);
    fixture.componentRef.setInput('code', 'abc');
    fixture.detectChanges();
    TestBed.inject(HttpTestingController).expectOne('/api/qr-codes/abc').flush(label);
    return { fixture, navigate };
  }

  it('opens the cymbal of an assigned label', async () => {
    const { fixture, navigate } = open({ status: 'ASSIGNED', cymbal: { id: 'c1' } });
    await fixture.whenStable();
    expect(navigate).toHaveBeenCalledWith(['/cymbals', 'c1'], { replaceUrl: true });
  });

  it('explains a label without a cymbal', async () => {
    const { fixture, navigate } = open({ status: 'LOST', cymbal: null });
    await fixture.whenStable();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('“Lost”');
    expect(navigate).not.toHaveBeenCalled();
  });
});
