import { formatDate, formatNumber, registerLocaleData } from '@angular/common';
import spanish from '@angular/common/locales/es';
import { Pipe, PipeTransform, signal } from '@angular/core';
import type { INTERFACE } from './es';

export type Language = 'en' | 'es';
/** A text of the interface that has a translation. */
export type Phrase = keyof typeof INTERFACE;
type Value = string | number | null | undefined;

registerLocaleData(spanish);

const STORED_AS = 'cymbal-vault.language';

const current = signal<Language>('en');
const texts = signal<Readonly<Record<string, string>>>({});
const patterns = signal<readonly { matches: RegExp; key: string }[]>([]);

/** The language of the interface. Whatever reads it is shown again after a change. */
export const language = current.asReadonly();

/** What was chosen before, otherwise what the browser prefers. The shop itself speaks Spanish. */
export function preferredLanguage(): Language {
  try {
    const stored = localStorage.getItem(STORED_AS);
    if (stored === 'en' || stored === 'es') {
      return stored;
    }
  } catch {
    // The browser keeps nothing for this page.
  }
  const inTheShop = /^\/explore(\/|$)/.test(location.pathname);
  return inTheShop || navigator.language.toLowerCase().startsWith('es') ? 'es' : 'en';
}

/** Switches everything at once, without reloading, so that nothing typed is lost. */
export async function useLanguage(next: Language): Promise<void> {
  if (next === 'es') {
    const { INTERFACE, SERVER } = await import('./es');
    texts.set({ ...SERVER, ...INTERFACE });
    patterns.set(
      Object.keys(SERVER)
        .filter((key) => key.includes('{'))
        .map((key) => ({ matches: patternOf(key), key })),
    );
  } else {
    texts.set({});
    patterns.set([]);
  }
  current.set(next);
  document.documentElement.lang = next;
}

export function rememberLanguage(chosen: Language): void {
  try {
    localStorage.setItem(STORED_AS, chosen);
  } catch {
    // It then lasts until the page is closed.
  }
}

/**
 * The text in the current language. The English text is the key, with {0}, {1}… for the values. Where
 * one English word needs several translations, a context comes first: "label|Lost".
 */
export function t(english: Phrase, ...values: Value[]): string {
  return translate(english, values);
}

function translate(english: string, values: Value[]): string {
  const text = texts()[english] ?? english.replace(/^\w+\|/, '');
  return values.length
    ? text.replace(/\{(\d)\}/g, (_, index) => String(values[+index] ?? ''))
    : text;
}

/** A sentence from the backend. It arrives in English with its values already filled in. */
export function fromServer(sentence: string): string {
  if (texts()[sentence]) {
    return translate(sentence, []);
  }
  for (const { matches, key } of patterns()) {
    const found = matches.exec(sentence);
    if (found) {
      // A value may be a text of its own, such as the name of a field.
      return translate(
        key,
        found.slice(1).map((value) => translate(value, [])),
      );
    }
  }
  return sentence;
}

function patternOf(key: string): RegExp {
  const escaped = key.replace(/[.*+?^$()|[\]\\]/g, '\\$&');
  return new RegExp(`^${escaped.replace(/\{\d\}/g, '(.+)')}$`);
}

/** For a text that is translated where it is shown. */
export const text = (english: Phrase): Phrase => english;

/** Names for codes. Each is translated whenever it is read. */
export function labels<T extends string>(english: Record<T, Phrase>): Record<T, string> {
  const translated = {} as Record<T, string>;
  for (const code of Object.keys(english) as T[]) {
    Object.defineProperty(translated, code, { enumerable: true, get: () => t(english[code]) });
  }
  return translated;
}

@Pipe({ name: 't', pure: false })
export class TranslatePipe implements PipeTransform {
  transform(english: Phrase, ...values: Value[]): string {
    return t(english, ...values);
  }
}

@Pipe({ name: 'fromServer', pure: false })
export class FromServerPipe implements PipeTransform {
  transform(sentence: string): string {
    return fromServer(sentence);
  }
}

/** Like Angular's own pipe, in the current language. */
@Pipe({ name: 'date', pure: false })
export class LocalDatePipe implements PipeTransform {
  transform(value: string | null | undefined, format: string): string {
    return value ? formatDate(value, format, locale()) : '';
  }
}

@Pipe({ name: 'number', pure: false })
export class LocalNumberPipe implements PipeTransform {
  transform(value: number | null | undefined, digits?: string): string {
    return value === null || value === undefined ? '' : localNumber(value, digits);
  }
}

/** The digits are minimum integers, a point, and the minimum and maximum of decimals: "1.0-2". */
export function localNumber(value: number, digits?: string): string {
  return formatNumber(value, locale(), digits);
}

const locale = () => (current() === 'es' ? 'es' : 'en-US');
