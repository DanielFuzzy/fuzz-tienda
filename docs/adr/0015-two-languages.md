# 15. English and Spanish, switched while the app runs

Status: accepted, 2026-12-24

## Context

The owner wants small flags that switch the whole app between English and Spanish at once. Angular's own
translation builds one app per language and has to reload to change it, which would lose what is typed.

## Decision

- `shared/i18n` holds a language signal, a `t` function and pipe, and pipes for dates and numbers. The
  English text in the code is the key, so templates stay readable. `es.ts` holds the Spanish, and is only
  downloaded when needed.
- The keys of `es.ts` are a type. A text without a translation doesn't compile.
- The first visit follows the browser. A click on a flag is remembered in that browser.
- The backend keeps writing English sentences with stable codes. The frontend translates them, also with
  values in them (`SERVER` in `es.ts`). An unknown sentence is shown in English.
- Requests carry the language in `Accept-Language`. Field checks answer in it, and a scan stores it with the
  draft, because the provider is asked later. The provider then writes what it saw in that language.
- What the owner typed is never translated.

## Consequences

- A new sentence in the backend needs a line in `SERVER`. Nothing but review notices when it is missing.
- An error or a scan result that is already on the screen keeps its language until it is requested again.
- Date fields show the format of the browser, which a page can't change.
- A third language needs another file like `es.ts` and a flag.
