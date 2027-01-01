import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Type } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { useLanguage } from '../../shared/i18n/i18n';
import { noticeText } from './notice-text';
import { PrivacyNote } from './privacy-note';
import { PrivacyPage } from './privacy-page';

const WHO = { name: 'Shop', address: 'Street 1, City', email: 'privacy@shop.example' };
const NOBODY = { name: null, address: null, email: null };

describe('The privacy notice', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
  });
  afterEach(() => useLanguage('en'));

  async function open<T>(
    page: Type<T>,
    who: object,
    role: 'client' | 'admin' | null = null,
  ): Promise<ComponentFixture<T>> {
    const fixture = TestBed.createComponent(page);
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/showroom/privacy').flush(who);
    http
      .match('/api/auth/session')
      .forEach((each) => each.flush({ authenticated: role !== null, role }));
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture;
  }

  it('says who is responsible, in the chosen language', async () => {
    const element: HTMLElement = (await open(PrivacyPage, WHO)).nativeElement;
    for (const part of Object.values(WHO)) {
      expect(element.textContent).toContain(part);
    }
    expect(element.querySelector('[role=status]')).toBeNull();
    expect(element.querySelectorAll('h2').length).toBe(9);
    await useLanguage('es');
    TestBed.tick();
    expect(element.textContent).toContain('Secretaría Anticorrupción y Buen Gobierno');
    expect(element.querySelector('time')!.textContent).toContain('diciembre');
  });

  it('is not shown to visitors and clients while the responsible is unknown', async () => {
    const element: HTMLElement = (await open(PrivacyPage, NOBODY, 'client')).nativeElement;
    expect(element.querySelector('h2')).toBeNull();
    expect(element.textContent).toContain('not published yet');
  });

  it('is a draft for admins while the responsible is unknown', async () => {
    const element: HTMLElement = (await open(PrivacyPage, NOBODY, 'admin')).nativeElement;
    expect(element.querySelector('[role=status]')!.textContent).toContain('Draft');
    expect(element.textContent).toContain('[address missing]');
  });

  it('says the same in both languages', () => {
    const shape = (language: 'en' | 'es') =>
      noticeText(language, WHO).map((each) => [
        each.paragraphs?.length,
        each.points?.length,
        each.after?.length,
      ]);
    expect(shape('es')).toEqual(shape('en'));
  });

  it('is short where data is asked for, and leads to the whole notice', async () => {
    const element: HTMLElement = (await open(PrivacyNote, WHO)).nativeElement;
    expect(element.textContent).toContain(WHO.name);
    expect(element.textContent).toContain(WHO.address);
    expect(element.querySelector('a')!.getAttribute('href')).toBe('/privacidad');
  });

  it('has no short version before it is published', async () => {
    const element: HTMLElement = (await open(PrivacyNote, NOBODY)).nativeElement;
    expect(element.textContent!.trim()).toBe('');
  });
});
