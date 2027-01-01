import {
  DestroyRef,
  Directive,
  Injectable,
  booleanAttribute,
  inject,
  input,
  signal,
} from '@angular/core';
import {
  CanDeactivateFn,
  NavigationCancel,
  NavigationEnd,
  NavigationError,
  Router,
} from '@angular/router';
import { t } from './i18n/i18n';
import { Questions } from './questions';

/** Knows whether anything on the page was typed and not saved, and asks before it is lost. */
@Injectable({ providedIn: 'root' })
export class Unsaved {
  private readonly questions = inject(Questions);
  private readonly checks = new Set<() => boolean>();
  /** The next change of page is fine: everything is saved, or the person gave it up. */
  private settled = false;
  private asking: Promise<boolean> | null = null;

  constructor() {
    inject(Router).events.subscribe((event) => {
      if (
        event instanceof NavigationEnd ||
        event instanceof NavigationCancel ||
        event instanceof NavigationError
      ) {
        this.settled = false;
      }
    });
    addEventListener('beforeunload', (event) => {
      if (this.any()) {
        event.preventDefault();
      }
    });
  }

  any(): boolean {
    return !this.settled && [...this.checks].some((check) => check());
  }

  /** Says how to find out. Returns what ends it. */
  watch(check: () => boolean): () => void {
    this.checks.add(check);
    return () => this.checks.delete(check);
  }

  /** To be called after saving, right before leaving the page. */
  settle(): void {
    this.settled = true;
  }

  async mayLeave(): Promise<boolean> {
    if (!this.any()) {
      return true;
    }
    this.asking ??= this.questions
      .ask({
        title: t('Leave without saving?'),
        detail: t('What you changed on this page is not saved yet.'),
        yes: t('Leave without saving'),
        no: t('Keep editing'),
        danger: true,
      })
      .finally(() => (this.asking = null));
    const leave = await this.asking;
    if (leave) {
      this.settle();
    }
    return leave;
  }
}

export const unsavedGuard: CanDeactivateFn<unknown> = () => inject(Unsaved).mayLeave();

/** For a page that can tell by itself whether something is not saved. In its constructor. */
export function protectUnsaved(check: () => boolean): void {
  inject(DestroyRef).onDestroy(inject(Unsaved).watch(check));
}

/**
 * For a form that disappears once it is saved or cancelled. Whatever is typed or chosen in it
 * counts as not saved until then.
 */
@Directive({
  selector: '[cvTyped]',
  host: { '(input)': 'typed.set(true)' },
})
export class Typed {
  /** False where something else keeps what is typed. */
  readonly cvTyped = input(true, { transform: booleanAttribute });
  protected readonly typed = signal(false);

  constructor() {
    protectUnsaved(() => this.cvTyped() && this.typed());
  }
}
