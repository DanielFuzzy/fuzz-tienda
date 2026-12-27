import { TestBed } from '@angular/core/testing';
import { CYMBAL_TYPES, options } from '../../features/collection/collection.api';
import { LABEL_STATUSES } from '../../features/qr/qr.api';
import { formatMoney } from '../money';
import { INTERFACE, SERVER } from './es';
import { fromServer, preferredLanguage, rememberLanguage, t, useLanguage } from './i18n';
import { LanguageSwitch } from './language-switch';

describe('languages', () => {
  afterEach(async () => {
    localStorage.clear();
    await useLanguage('en');
  });

  it('switches with the flags and remembers the choice', async () => {
    const fixture = TestBed.createComponent(LanguageSwitch);
    await fixture.whenStable();
    const [english, spanish] = fixture.nativeElement.querySelectorAll('button');
    expect(english.getAttribute('aria-pressed')).toBe('true');
    spanish.click();
    await vi.waitFor(() => expect(document.documentElement.lang).toBe('es'));
    await fixture.whenStable();
    expect(spanish.getAttribute('aria-pressed')).toBe('true');
    expect(fixture.nativeElement.querySelector('[role=group]').ariaLabel).toBe('Idioma');
    expect(preferredLanguage()).toBe('es');
  });

  it('greets visitors of the shop in Spanish until they choose', () => {
    const before = location.pathname;
    try {
      history.replaceState(null, '', '/explorer');
      expect(preferredLanguage()).toBe('en');
      history.replaceState(null, '', '/explore/catalog');
      expect(preferredLanguage()).toBe('es');
      rememberLanguage('en');
      expect(preferredLanguage()).toBe('en');
    } finally {
      history.replaceState(null, '', before);
    }
  });

  it('translates texts, names of codes and amounts', async () => {
    const types = options(CYMBAL_TYPES);
    expect(t('Page {0} of {1}', 1, 3)).toBe('Page 1 of 3');
    expect(LABEL_STATUSES.LOST).toBe('Lost');
    await useLanguage('es');
    expect(t('Page {0} of {1}', 1, 3)).toBe('Página 1 de 3');
    expect(LABEL_STATUSES.LOST).toBe('Perdida');
    expect(types.find((type) => type.value === 'BELL')?.label).toBe('Campana');
    expect(formatMoney({ amount: 12345.5, currency: 'EUR' })).toMatch(/^12\.345,50\s€$/);
  });

  it('translates sentences of the backend, also those with values', async () => {
    const sentence = 'Lift 2 cymbals first.';
    expect(fromServer(sentence)).toBe(sentence);
    await useLanguage('es');
    expect(fromServer(sentence)).toBe('Levanta antes 2 platillos.');
    expect(fromServer('Lift 1 cymbal first.')).toBe('Levanta antes 1 platillo.');
    expect(fromServer('Serial number must be at most 120 characters')).toBe(
      'Número de serie: como máximo 120 caracteres',
    );
    expect(
      fromServer("The page can't be reached. Enter the details yourself, or attach a screenshot"),
    ).toBe(
      'No se puede acceder a la página. Escribe los datos tú o adjunta una captura de pantalla',
    );
    expect(fromServer('Something new')).toBe('Something new');
  });

  it('keeps every value in the translation', () => {
    const values = (text: string) => [...new Set(text.match(/\{\d\}/g))].sort();
    for (const [english, spanish] of Object.entries({ ...SERVER, ...INTERFACE })) {
      expect(values(spanish), english).toEqual(values(english));
    }
  });
});
