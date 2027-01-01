import { Injectable, effect, inject, signal } from '@angular/core';
import { Title } from '@angular/platform-browser';
import { RouterStateSnapshot, TitleStrategy } from '@angular/router';
import { SHOP_NAME } from '../brand-logo';
import { Phrase, t } from './i18n';

/** What a page is about, such as the name of a cymbal, once the page knows it. */
@Injectable({ providedIn: 'root' })
export class PageSubject {
  /** Whoever sets it takes it back when the page is left. */
  readonly name = signal<string | null>(null);
}

/** The title of the browser tab, also after a change of language. */
@Injectable()
export class PageTitles extends TitleStrategy {
  private readonly title = inject(Title);
  private readonly subject = inject(PageSubject);
  private readonly page = signal<Phrase | undefined>(undefined);

  constructor() {
    super();
    effect(() => {
      const page = this.page();
      const name = this.subject.name() ?? (page && t(page));
      this.title.setTitle(name ? `${name} · ${SHOP_NAME}` : SHOP_NAME);
    });
  }

  override updateTitle(snapshot: RouterStateSnapshot): void {
    this.page.set(this.buildTitle(snapshot) as Phrase | undefined);
  }
}
