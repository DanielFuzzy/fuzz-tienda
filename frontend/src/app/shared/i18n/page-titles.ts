import { Injectable, effect, inject, signal } from '@angular/core';
import { Title } from '@angular/platform-browser';
import { RouterStateSnapshot, TitleStrategy } from '@angular/router';
import { Phrase, t } from './i18n';

/** The title of the browser tab, also after a change of language. */
@Injectable()
export class PageTitles extends TitleStrategy {
  private readonly title = inject(Title);
  private readonly page = signal<Phrase | undefined>(undefined);

  constructor() {
    super();
    effect(() => {
      const page = this.page();
      this.title.setTitle(page ? `${t(page)} · Cymbal Vault` : 'Cymbal Vault');
    });
  }

  override updateTitle(snapshot: RouterStateSnapshot): void {
    this.page.set(this.buildTitle(snapshot) as Phrase | undefined);
  }
}
