import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { useLanguage } from '../../shared/i18n/i18n';
import { Messages } from '../../shared/messages';
import { Questions } from '../../shared/questions';
import { CatalogPage } from './catalog-page';

describe('the models and manufacturers', () => {
  it('are only deleted after a yes', async () => {
    await useLanguage('en');
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const questions = TestBed.inject(Questions);
    const fixture = TestBed.createComponent(CatalogPage);
    const page: HTMLElement = fixture.nativeElement;
    fixture.detectChanges();
    http.expectOne('/api/manufacturers').flush([{ id: 'p', name: 'Paiste', modelCount: 0 }]);
    http.expectOne('/api/cymbal-models').flush([]);
    await fixture.whenStable();
    const press = () =>
      page.querySelector<HTMLButtonElement>('[aria-label="Delete Paiste"]')!.click();

    press();
    expect(questions.asked()).toMatchObject({ title: 'Delete Paiste?', danger: true });
    http.expectNone({ method: 'DELETE' });
    questions.answer(false);
    await fixture.whenStable();
    http.expectNone({ method: 'DELETE' });

    press();
    questions.answer(true);
    await vi.waitFor(() =>
      http.expectOne({ method: 'DELETE', url: '/api/manufacturers/p' }).flush(null),
    );
    await vi.waitFor(() => expect(TestBed.inject(Messages).text()).toBe('Paiste is deleted.'));
  });
});
